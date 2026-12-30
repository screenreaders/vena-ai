package pl.proactivelive.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONException;
import org.json.JSONObject;
import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.DataChannel;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.JavaI420Buffer;
import org.webrtc.MediaConstraints;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RtpTransceiver;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.VideoFrame;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;
import org.webrtc.audio.JavaAudioDeviceModule;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.OkHttpClient;
import okhttp3.Response;

/** Native Android WebRTC transport for the GPT-Live session API. */
final class OpenAiLiveTransport implements PeerConnection.Observer, DataChannel.Observer {
    static final String ENDPOINT = "https://api.openai.com/v1/live/sessions";
    static final String MODEL_ID = "gpt-live-1.2";
    private static final String DATA_CHANNEL_LABEL = "oai-events";
    private static final long VIDEO_FRAME_INTERVAL_NS = TimeUnit.MILLISECONDS.toNanos(180);
    private static final int MAX_VIDEO_WIDTH = 640;
    private static final int MAX_VIDEO_HEIGHT = 480;
    private static final AtomicBoolean WEBRTC_INITIALIZED = new AtomicBoolean();

    interface Listener {
        void onConnected();
        void onTranscript(boolean fromModel, String text);
        void onTurnComplete();
        void onToolRequested(ToolCall tool);
        void onEnded(int status);
        void onFailure(Throwable error);
    }

    record ToolCall(String delegationId, String callId, String name, JSONObject arguments) { }

    private final Context context;
    private final OpenAIAPIKeyStore keys;
    private final String instruction;
    private final String greeting;
    private final String voice;
    private final List<HistoryStore.Entry> history;
    private final boolean lightControl;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService videoWorker = Executors.newSingleThreadExecutor();
    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build();
    private final AtomicBoolean started = new AtomicBoolean();
    private final AtomicBoolean closing = new AtomicBoolean();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicBoolean videoPending = new AtomicBoolean();
    private final Object rtcLock = new Object();
    private final OpenAiLiveEventProtocol eventProtocol = new OpenAiLiveEventProtocol();

    enum DiagnosticStage { KEY_LOAD, WEBRTC_SETUP, SDP_OFFER, SESSION_REQUEST, SDP_ANSWER, SESSION_STARTED, CONNECTED }

    private volatile Listener listener;
    private volatile boolean ready;
    private volatile DiagnosticStage diagnosticStage = DiagnosticStage.KEY_LOAD;
    private volatile int microphoneGeneration;
    private volatile int videoGeneration;
    private volatile long lastVideoFrameNs;
    private volatile CountDownLatch iceGathered;
    private volatile PeerConnectionFactory factory;
    private volatile JavaAudioDeviceModule audioDeviceModule;
    private volatile EglBase eglBase;
    private volatile PeerConnection peer;
    private volatile okhttp3.Call sessionRequest;
    private volatile DataChannel dataChannel;
    private volatile AudioSource audioSource;
    private volatile AudioTrack audioTrack;
    private volatile VideoSource videoSource;
    private volatile VideoTrack videoTrack;

    OpenAiLiveTransport(Context context, String instruction, String greeting, String voice,
            List<HistoryStore.Entry> history, boolean lightControl, Listener listener) {
        this.context = context.getApplicationContext();
        this.instruction = instruction == null ? "" : instruction;
        this.greeting = greeting == null ? "" : greeting;
        this.voice = voice;
        this.history = List.copyOf(history);
        this.lightControl = lightControl;
        this.listener = listener;
        try {
            keys = new OpenAIAPIKeyStore(this.context);
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("OpenAI key store unavailable", error);
        }
    }

    void setListener(Listener value) {
        listener = value;
    }

    void start() {
        if (!started.compareAndSet(false, true) || closed.get()) return;
        worker.execute(this::connect);
    }

    private void connect() {
        try {
            diagnosticStage = DiagnosticStage.KEY_LOAD;
            String key = keys.read();
            if (key == null || key.isEmpty()) throw new IOException("OpenAI API key is required");
            diagnosticStage = DiagnosticStage.WEBRTC_SETUP;
            initializePeerConnection();
            diagnosticStage = DiagnosticStage.SDP_OFFER;
            SessionDescription offer = createOfferAndWaitForIce();
            JSONObject session = OpenAiLiveSessionProtocol.makeSession(instruction, greeting, voice, history, lightControl);
            diagnosticStage = DiagnosticStage.SESSION_REQUEST;
            okhttp3.Request request = OpenAiLiveSessionProtocol.makeRequest(key, session, offer.description);
            key = null;
            String answer;
            okhttp3.Call sessionCall = http.newCall(request);
            sessionRequest = sessionCall;
            if (closing.get() || closed.get()) sessionCall.cancel();
            try (Response response = sessionCall.execute()) {
                String body = response.body() == null ? "" : response.body().string();
                answer = OpenAiLiveSessionProtocol.answerSdp(response.code(), body);
            } finally {
                if (sessionRequest == sessionCall) sessionRequest = null;
            }
            diagnosticStage = DiagnosticStage.SDP_ANSWER;
            setRemoteDescriptionAndWait(answer);
            diagnosticStage = DiagnosticStage.SESSION_STARTED;
            if (!awaitSessionStart()) throw new IOException("OpenAI Live did not start the session in time");
        } catch (Throwable error) {
            fail(error);
        }
    }

    DiagnosticStage diagnosticStage() {
        return diagnosticStage;
    }

    static String diagnosticCode(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (current instanceof java.net.UnknownHostException) return "DNS_ERROR";
            if (current instanceof javax.net.ssl.SSLException) return "TLS_ERROR";
            if (current instanceof java.net.SocketTimeoutException) return "NETWORK_TIMEOUT";
            if (current instanceof SecurityException) return "SECURITY_ERROR";
            String message = current.getMessage();
            if (message == null) continue;
            if (message.contains("OpenAI API key is required")) return "NO_KEY";
            if (message.contains("WebRTC ICE connection failed")) return "ICE_FAILED";
            if (message.contains("did not start the session in time")) return "SESSION_START_TIMEOUT";
            if (message.contains("MODEL_RESPONSE_TIMEOUT")) return "MODEL_RESPONSE_TIMEOUT";
            if (message.contains("DIAGNOSTIC_REQUEST_FAILED")) return "DIAGNOSTIC_REQUEST_FAILED";
            java.util.regex.Matcher provider = java.util.regex.Pattern
                    .compile("OpenAI Live reported an error code: ([A-Za-z0-9_-]{1,64})")
                    .matcher(message);
            if (provider.find()) return "PROVIDER_" + provider.group(1).toUpperCase(java.util.Locale.ROOT);
            java.util.regex.Matcher status = java.util.regex.Pattern
                    .compile("OpenAI Live request failed with HTTP ([0-9]{3})").matcher(message);
            if (status.find()) return "HTTP_" + status.group(1);
            if (message.contains("OpenAI Live reported an error")) return "PROVIDER_ERROR";
            if (message.contains("Timed out waiting for")) return "WEBRTC_TIMEOUT";
        }
        return "TRANSPORT_ERROR";
    }

    private void initializePeerConnection() throws IOException {
        if (WEBRTC_INITIALIZED.compareAndSet(false, true)) {
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context)
                    .createInitializationOptions());
        }
        audioDeviceModule = JavaAudioDeviceModule.builder(context).createAudioDeviceModule();
        eglBase = EglBase.create();
        factory = PeerConnectionFactory.builder()
                .setAudioDeviceModule(audioDeviceModule)
                .setVideoEncoderFactory(new DefaultVideoEncoderFactory(eglBase.getEglBaseContext(), true, true))
                .setVideoDecoderFactory(new DefaultVideoDecoderFactory(eglBase.getEglBaseContext()))
                .createPeerConnectionFactory();
        PeerConnection.RTCConfiguration configuration = new PeerConnection.RTCConfiguration(Collections.emptyList());
        configuration.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
        peer = factory.createPeerConnection(configuration, this);
        if (peer == null) throw new IOException("Could not create the WebRTC peer connection");

        DataChannel.Init dataOptions = new DataChannel.Init();
        dataOptions.ordered = true;
        dataChannel = peer.createDataChannel(DATA_CHANNEL_LABEL, dataOptions);
        if (dataChannel == null) throw new IOException("Could not create the GPT-Live event channel");
        dataChannel.registerObserver(this);

        audioSource = factory.createAudioSource(new MediaConstraints());
        audioTrack = factory.createAudioTrack("proactiview-openai-audio", audioSource);
        audioTrack.setEnabled(false);
        if (peer.addTrack(audioTrack, Collections.singletonList("proactiview-openai")) == null) {
            throw new IOException("Could not add the WebRTC microphone track");
        }

        videoSource = factory.createVideoSource(false);
        videoSource.adaptOutputFormat(MAX_VIDEO_WIDTH, MAX_VIDEO_HEIGHT, 6);
        videoTrack = factory.createVideoTrack("proactiview-openai-video", videoSource);
        videoTrack.setEnabled(false);
        videoSource.getCapturerObserver().onCapturerStarted(true);
        RtpTransceiver.RtpTransceiverInit videoInit = new RtpTransceiver.RtpTransceiverInit(
                RtpTransceiver.RtpTransceiverDirection.SEND_ONLY,
                Collections.singletonList("proactiview-openai"));
        if (peer.addTransceiver(videoTrack, videoInit) == null) {
            throw new IOException("Could not add the WebRTC video track");
        }
    }

    private SessionDescription createOfferAndWaitForIce() throws Exception {
        CountDownLatch offerReady = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        iceGathered = new CountDownLatch(1);
        peer.createOffer(new SdpObserver() {
            @Override public void onCreateSuccess(SessionDescription offer) {
                peer.setLocalDescription(new SdpObserver() {
                    @Override public void onCreateSuccess(SessionDescription ignored) { }
                    @Override public void onSetSuccess() { offerReady.countDown(); }
                    @Override public void onCreateFailure(String error) { }
                    @Override public void onSetFailure(String error) {
                        failure.set(new IOException("Could not apply the local WebRTC offer"));
                        offerReady.countDown();
                    }
                }, offer);
            }
            @Override public void onSetSuccess() { }
            @Override public void onCreateFailure(String error) {
                failure.set(new IOException("Could not create the WebRTC offer"));
                offerReady.countDown();
            }
            @Override public void onSetFailure(String error) {
                failure.set(new IOException("Could not apply the local WebRTC offer"));
                offerReady.countDown();
            }
        }, new MediaConstraints());
        await(offerReady, failure, "local WebRTC offer");
        if (peer.iceGatheringState() == PeerConnection.IceGatheringState.COMPLETE) iceGathered.countDown();
        if (!iceGathered.await(20, TimeUnit.SECONDS)) throw new IOException("WebRTC ICE gathering timed out");
        SessionDescription local = peer.getLocalDescription();
        if (local == null || local.description == null || !local.description.startsWith("v=")) {
            throw new IOException("WebRTC produced an invalid local offer");
        }
        return local;
    }

    private void setRemoteDescriptionAndWait(String sdp) throws Exception {
        CountDownLatch applied = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        peer.setRemoteDescription(new SdpObserver() {
            @Override public void onCreateSuccess(SessionDescription ignored) { }
            @Override public void onSetSuccess() { applied.countDown(); }
            @Override public void onCreateFailure(String error) { }
            @Override public void onSetFailure(String error) {
                failure.set(new IOException("Could not apply the OpenAI WebRTC answer"));
                applied.countDown();
            }
        }, new SessionDescription(SessionDescription.Type.ANSWER, sdp));
        await(applied, failure, "remote WebRTC answer");
    }

    private static void await(CountDownLatch latch, AtomicReference<Throwable> failure, String step)
            throws Exception {
        if (!latch.await(20, TimeUnit.SECONDS)) throw new IOException("Timed out waiting for " + step);
        Throwable error = failure.get();
        if (error != null) throw new IOException(error.getMessage());
    }

    private boolean awaitSessionStart() throws InterruptedException {
        long deadline = SystemClock.elapsedRealtime() + TimeUnit.SECONDS.toMillis(30);
        while (!ready && !closed.get() && SystemClock.elapsedRealtime() < deadline) {
            Thread.sleep(25);
        }
        return ready;
    }

    boolean setMicrophoneEnabled(boolean enabled) {
        AudioTrack track = audioTrack;
        if (track == null || closed.get() || closing.get()) return false;
        track.setEnabled(enabled);
        return true;
    }

    int replaceMicrophone() {
        return ++microphoneGeneration;
    }

    int replaceCamera() {
        int token = ++videoGeneration;
        videoPending.set(false);
        VideoTrack track = videoTrack;
        if (track != null) track.setEnabled(false);
        return token;
    }

    boolean requestDiagnosticReply() {
        if (!ready || closing.get()) return false;
        try {
            return sendEvent(OpenAiLiveSessionProtocol.diagnosticPromptEvent());
        } catch (JSONException | RuntimeException error) {
            return false;
        }
    }

    boolean sendText(String text) {
        if (!ready || closing.get() || text == null || text.isEmpty() || text.length() > 1200) return false;
        try {
            for (JSONObject event : OpenAiLiveSessionProtocol.userTextEvents(text)) {
                if (!sendEvent(event)) return false;
            }
            return true;
        } catch (JSONException | RuntimeException error) {
            return false;
        }
    }

    boolean sendToolResponse(String callId, JSONObject output) {
        if (!ready || closing.get()) return false;
        try {
            for (JSONObject event : OpenAiLiveSessionProtocol.toolOutputEvents(callId, output)) {
                if (!sendEvent(event)) return false;
            }
            return true;
        } catch (JSONException | RuntimeException error) {
            return false;
        }
    }

    boolean sendVideo(int token, byte[] jpeg, long receivedUptimeNanos) {
        if (!ready || closing.get() || jpeg == null || jpeg.length == 0 || token != videoGeneration) return false;
        long now = SystemClock.elapsedRealtimeNanos();
        if (now - lastVideoFrameNs < VIDEO_FRAME_INTERVAL_NS || !videoPending.compareAndSet(false, true)) return false;
        lastVideoFrameNs = now;
        byte[] frame = Arrays.copyOf(jpeg, jpeg.length);
        videoWorker.execute(() -> {
            try {
                if (!closed.get() && !closing.get() && token == videoGeneration) {
                    pushJpegFrame(frame, receivedUptimeNanos);
                }
            } catch (RuntimeException error) {
                fail(error);
            } finally {
                videoPending.set(false);
                Arrays.fill(frame, (byte) 0);
            }
        });
        return true;
    }

    private void pushJpegFrame(byte[] jpeg, long receivedUptimeNanos) {
        VideoSource source = videoSource;
        VideoTrack track = videoTrack;
        if (source == null || track == null || closed.get() || closing.get()) return;
        Bitmap bitmap = decodeFrame(jpeg);
        if (bitmap == null) return;
        try {
            int width = bitmap.getWidth() & ~1;
            int height = bitmap.getHeight() & ~1;
            if (width < 2 || height < 2) return;
            if (width != bitmap.getWidth() || height != bitmap.getHeight()) {
                Bitmap even = Bitmap.createBitmap(bitmap, 0, 0, width, height);
                if (even != bitmap) bitmap.recycle();
                bitmap = even;
            }
            JavaI420Buffer buffer = JavaI420Buffer.allocate(width, height);
            convertArgbToI420(bitmap, buffer);
            long timestamp = receivedUptimeNanos > 0 ? receivedUptimeNanos : SystemClock.elapsedRealtimeNanos();
            VideoFrame videoFrame = new VideoFrame(buffer, 0, timestamp);
            track.setEnabled(true);
            source.getCapturerObserver().onFrameCaptured(videoFrame);
            videoFrame.release();
        } finally {
            if (!bitmap.isRecycled()) bitmap.recycle();
        }
    }

    private static Bitmap decodeFrame(byte[] jpeg) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = 1;
        while (bounds.outWidth / sample > MAX_VIDEO_WIDTH * 2
                || bounds.outHeight / sample > MAX_VIDEO_HEIGHT * 2) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        Bitmap decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
        if (decoded == null) return null;
        float scale = Math.min(1f, Math.min(MAX_VIDEO_WIDTH / (float) decoded.getWidth(),
                MAX_VIDEO_HEIGHT / (float) decoded.getHeight()));
        int width = Math.max(2, ((int) (decoded.getWidth() * scale)) & ~1);
        int height = Math.max(2, ((int) (decoded.getHeight() * scale)) & ~1);
        if (width == decoded.getWidth() && height == decoded.getHeight()) return decoded;
        Bitmap scaled = Bitmap.createScaledBitmap(decoded, width, height, true);
        if (scaled != decoded) decoded.recycle();
        return scaled;
    }

    private static void convertArgbToI420(Bitmap bitmap, JavaI420Buffer output) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        ByteBuffer yPlane = output.getDataY();
        ByteBuffer uPlane = output.getDataU();
        ByteBuffer vPlane = output.getDataV();
        for (int row = 0; row < height; row++) {
            for (int column = 0; column < width; column++) {
                int color = pixels[row * width + column];
                int red = (color >> 16) & 0xff;
                int green = (color >> 8) & 0xff;
                int blue = color & 0xff;
                int y = ((66 * red + 129 * green + 25 * blue + 128) >> 8) + 16;
                yPlane.put(row * output.getStrideY() + column, (byte) clamp(y));
                if ((row & 1) == 0 && (column & 1) == 0) {
                    int color2 = pixels[row * width + column + 1];
                    int color3 = pixels[(row + 1) * width + column];
                    int color4 = pixels[(row + 1) * width + column + 1];
                    int uSum = chromaU(color) + chromaU(color2) + chromaU(color3) + chromaU(color4);
                    int vSum = chromaV(color) + chromaV(color2) + chromaV(color3) + chromaV(color4);
                    int chromaIndex = (row / 2) * output.getStrideU() + column / 2;
                    uPlane.put(chromaIndex, (byte) clamp(uSum / 4));
                    vPlane.put((row / 2) * output.getStrideV() + column / 2, (byte) clamp(vSum / 4));
                }
            }
        }
        Arrays.fill(pixels, 0);
    }

    private static int chromaU(int color) {
        int red = (color >> 16) & 0xff, green = (color >> 8) & 0xff, blue = color & 0xff;
        return ((-38 * red - 74 * green + 112 * blue + 128) >> 8) + 128;
    }

    private static int chromaV(int color) {
        int red = (color >> 16) & 0xff, green = (color >> 8) & 0xff, blue = color & 0xff;
        return ((112 * red - 94 * green - 18 * blue + 128) >> 8) + 128;
    }

    private static int clamp(int value) { return Math.min(255, Math.max(0, value)); }

    void stopVideo() {
        replaceCamera();
    }

    private boolean sendEvent(JSONObject value) {
        DataChannel channel = dataChannel;
        if (!ready || channel == null || channel.state() != DataChannel.State.OPEN || closing.get() || closed.get()) {
            return false;
        }
        try {
            JSONObject event = new JSONObject(value.toString()).put("event_id", UUID.randomUUID().toString());
            ByteBuffer data = ByteBuffer.wrap(event.toString().getBytes(StandardCharsets.UTF_8));
            synchronized (rtcLock) {
                return channel.send(new DataChannel.Buffer(data, false));
            }
        } catch (JSONException | RuntimeException error) {
            return false;
        }
    }

    private void handleEvent(JSONObject event) {
        for (OpenAiLiveEventProtocol.Action action : eventProtocol.accept(event)) {
            switch (action.kind()) {
                case SESSION_STARTED -> {
                    if (ready || closed.get()) continue;
                    ready = true;
                    diagnosticStage = DiagnosticStage.CONNECTED;
                    emit(Listener::onConnected);
                }
                case SESSION_CLOSED -> {
                    ready = false;
                    finishClose(true, 0);
                }
                case FAILURE -> fail(new IOException(action.text()));
                case TRANSCRIPT -> emitTranscript(action.fromModel(), action.text());
                case TURN_COMPLETE -> emit(Listener::onTurnComplete);
                case TOOL_REQUESTED -> {
                    ToolCall call = new ToolCall(action.delegationId(), action.callId(),
                            action.name(), action.arguments());
                    emit(listener -> listener.onToolRequested(call));
                }
            }
        }
    }

    private void emitTranscript(boolean fromModel, String text) {
        if (text == null || text.isEmpty()) return;
        emit(listener -> listener.onTranscript(fromModel, text));
    }

    private void emit(java.util.function.Consumer<Listener> event) {
        Listener current = listener;
        if (current != null) main.post(() -> {
            Listener target = listener;
            if (target != null && !closed.get()) event.accept(target);
        });
    }

    private void fail(Throwable error) {
        if (closed.get() || !closing.get()) {
            Listener current = listener;
            if (current != null) main.post(() -> {
                Listener target = listener;
                if (target != null && !closed.get()) target.onFailure(error);
            });
            finishClose(false, 0);
        }
    }

    void close() {
        if (!closing.compareAndSet(false, true) || closed.get()) return;
        okhttp3.Call pendingRequest = sessionRequest;
        if (pendingRequest != null) pendingRequest.cancel();
        AudioTrack microphone = audioTrack;
        if (microphone != null) microphone.setEnabled(false);
        VideoTrack camera = videoTrack;
        if (camera != null) camera.setEnabled(false);
        if (ready && sendCloseEvent()) {
            main.postDelayed(() -> finishClose(false, 0), 3000);
        } else {
            finishClose(false, 0);
        }
    }

    private boolean sendCloseEvent() {
        DataChannel channel = dataChannel;
        if (channel == null || channel.state() != DataChannel.State.OPEN) return false;
        try {
            JSONObject event = new JSONObject().put("type", "session.close")
                    .put("event_id", UUID.randomUUID().toString());
            synchronized (rtcLock) {
                return channel.send(new DataChannel.Buffer(
                        ByteBuffer.wrap(event.toString().getBytes(StandardCharsets.UTF_8)), false));
            }
        } catch (JSONException | RuntimeException error) {
            return false;
        }
    }

    private void finishClose(boolean notifyEnded, int status) {
        if (!closed.compareAndSet(false, true)) return;
        ready = false;
        main.removeCallbacksAndMessages(null);
        worker.execute(this::disposeRtcResources);
        videoWorker.shutdownNow();
        worker.shutdown();
        if (notifyEnded) {
            Listener current = listener;
            if (current != null) main.post(() -> current.onEnded(status));
        }
    }

    private void disposeRtcResources() {
        DataChannel channel = dataChannel;
        dataChannel = null;
        if (channel != null) {
            try { channel.unregisterObserver(); } catch (RuntimeException ignored) { }
            try { channel.close(); } catch (RuntimeException ignored) { }
            try { channel.dispose(); } catch (RuntimeException ignored) { }
        }
        PeerConnection connection = peer;
        peer = null;
        if (connection != null) {
            try { connection.close(); } catch (RuntimeException ignored) { }
            try { connection.dispose(); } catch (RuntimeException ignored) { }
        }
        VideoTrack outgoingVideo = videoTrack;
        videoTrack = null;
        if (outgoingVideo != null) try { outgoingVideo.dispose(); } catch (RuntimeException ignored) { }
        VideoSource outgoingVideoSource = videoSource;
        videoSource = null;
        if (outgoingVideoSource != null) {
            try { outgoingVideoSource.getCapturerObserver().onCapturerStopped(); } catch (RuntimeException ignored) { }
            try { outgoingVideoSource.dispose(); } catch (RuntimeException ignored) { }
        }
        AudioTrack outgoingAudio = audioTrack;
        audioTrack = null;
        if (outgoingAudio != null) try { outgoingAudio.dispose(); } catch (RuntimeException ignored) { }
        AudioSource outgoingAudioSource = audioSource;
        audioSource = null;
        if (outgoingAudioSource != null) try { outgoingAudioSource.dispose(); } catch (RuntimeException ignored) { }
        PeerConnectionFactory outgoingFactory = factory;
        factory = null;
        if (outgoingFactory != null) try { outgoingFactory.dispose(); } catch (RuntimeException ignored) { }
        JavaAudioDeviceModule outgoingAudioDevice = audioDeviceModule;
        audioDeviceModule = null;
        if (outgoingAudioDevice != null) try { outgoingAudioDevice.release(); } catch (RuntimeException ignored) { }
        EglBase outgoingEgl = eglBase;
        eglBase = null;
        if (outgoingEgl != null) try { outgoingEgl.release(); } catch (RuntimeException ignored) { }
    }

    @Override public void onSignalingChange(PeerConnection.SignalingState state) { }
    @Override public void onIceConnectionChange(PeerConnection.IceConnectionState state) {
        if (state == PeerConnection.IceConnectionState.FAILED) fail(new IOException("WebRTC ICE connection failed"));
    }
    @Override public void onIceConnectionReceivingChange(boolean receiving) { }
    @Override public void onIceGatheringChange(PeerConnection.IceGatheringState state) {
        CountDownLatch latch = iceGathered;
        if (state == PeerConnection.IceGatheringState.COMPLETE && latch != null) latch.countDown();
    }
    @Override public void onIceCandidate(org.webrtc.IceCandidate candidate) { }
    @Override public void onIceCandidatesRemoved(org.webrtc.IceCandidate[] candidates) { }
    @Override public void onAddStream(org.webrtc.MediaStream stream) { }
    @Override public void onRemoveStream(org.webrtc.MediaStream stream) { }
    @Override public void onDataChannel(DataChannel channel) {
        if (dataChannel == null) {
            dataChannel = channel;
            channel.registerObserver(this);
        }
    }
    @Override public void onRenegotiationNeeded() { }

    @Override public void onBufferedAmountChange(long previousAmount) { }
    @Override public void onStateChange() { }
    @Override public void onMessage(DataChannel.Buffer buffer) {
        if (buffer == null || buffer.binary) return;
        try {
            ByteBuffer data = buffer.data.slice();
            byte[] bytes = new byte[data.remaining()];
            data.get(bytes);
            JSONObject event = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            Arrays.fill(bytes, (byte) 0);
            handleEvent(event);
        } catch (JSONException | RuntimeException error) {
            fail(new IOException("OpenAI Live sent an invalid event"));
        }
    }
}
