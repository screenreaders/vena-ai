#include "include/vena_settings_applet_catalog.h"

#include <string.h>

typedef struct setting_route {
    int32_t setting_id;
    const char *key;
    int32_t applet_id;
} setting_route;

static const int32_t APPLETS[] = {
    VENA_SETTINGS_APPLET_SPEECH,
    VENA_SETTINGS_APPLET_MODELS,
    VENA_SETTINGS_APPLET_SHORTCUTS,
    VENA_SETTINGS_APPLET_INTEGRATIONS,
    VENA_SETTINGS_APPLET_HELP,
    VENA_SETTINGS_APPLET_DIAGNOSTICS,
    VENA_SETTINGS_APPLET_CHANGES,
    VENA_SETTINGS_APPLET_ABOUT
};

static const setting_route SETTING_ROUTES[] = {
    {VENA_SETTING_SPEECH_LANGUAGE, "speech.language", VENA_SETTINGS_APPLET_SPEECH},
    {VENA_SETTING_SPEECH_VOICE, "speech.voice", VENA_SETTINGS_APPLET_SPEECH},
    {VENA_SETTING_LOCAL_TTS, "speech.local_tts", VENA_SETTINGS_APPLET_SPEECH},
    {VENA_SETTING_LOCAL_TTS_SPEED, "speech.local_tts.speed", VENA_SETTINGS_APPLET_SPEECH},
    {VENA_SETTING_LOCAL_TTS_VOLUME, "speech.local_tts.volume", VENA_SETTINGS_APPLET_SPEECH},
    {VENA_SETTING_TRANSCRIPTION, "speech.transcription", VENA_SETTINGS_APPLET_SPEECH},
    {VENA_SETTING_ECHO_PROTECTION, "speech.echo_protection", VENA_SETTINGS_APPLET_SPEECH},
    {VENA_SETTING_SYSTEM_PROMPT, "models.system_prompt", VENA_SETTINGS_APPLET_MODELS},
    {VENA_SETTING_GREETING, "models.greeting", VENA_SETTINGS_APPLET_MODELS},
    {VENA_SETTING_MODEL_PROVIDER, "models.provider", VENA_SETTINGS_APPLET_MODELS},
    {VENA_SETTING_GEMINI_API_KEY, "models.gemini.api_key", VENA_SETTINGS_APPLET_MODELS},
    {VENA_SETTING_GEMINI_MODEL, "models.gemini.model", VENA_SETTINGS_APPLET_MODELS},
    {VENA_SETTING_OPENAI_API_KEY, "models.openai.api_key", VENA_SETTINGS_APPLET_MODELS},
    {VENA_SETTING_OPENAI_MODEL, "models.openai.model", VENA_SETTINGS_APPLET_MODELS},
    {VENA_SETTING_OPENAI_VOICE, "models.openai.voice", VENA_SETTINGS_APPLET_MODELS},
    {VENA_SETTING_QWEN_API_KEY, "models.qwen.api_key", VENA_SETTINGS_APPLET_MODELS},
    {VENA_SETTING_QWEN_MODEL, "models.qwen.model", VENA_SETTINGS_APPLET_MODELS},
    {VENA_SETTING_QWEN_REGION, "models.qwen.region", VENA_SETTINGS_APPLET_MODELS},
    {VENA_SETTING_QWEN_WORKSPACE, "models.qwen.workspace", VENA_SETTINGS_APPLET_MODELS},
    {VENA_SETTING_SHORTCUT_SHAKE, "shortcuts.shake", VENA_SETTINGS_APPLET_SHORTCUTS},
    {VENA_SETTING_SHORTCUT_SENSITIVITY, "shortcuts.sensitivity", VENA_SETTINGS_APPLET_SHORTCUTS},
    {VENA_SETTING_SHORTCUT_PIN_CONVERSATION, "shortcuts.pin_conversation", VENA_SETTINGS_APPLET_SHORTCUTS},
    {VENA_SETTING_META_REGISTRATION, "integrations.meta.registration", VENA_SETTINGS_APPLET_INTEGRATIONS},
    {VENA_SETTING_META_CAMERA_PERMISSION, "integrations.meta.camera.permission", VENA_SETTINGS_APPLET_INTEGRATIONS},
    {VENA_SETTING_PHONE_CAMERA_QUALITY, "integrations.phone.camera.quality", VENA_SETTINGS_APPLET_INTEGRATIONS},
    {VENA_SETTING_META_CAMERA_QUALITY, "integrations.meta.camera.quality", VENA_SETTINGS_APPLET_INTEGRATIONS},
    {VENA_SETTING_AUTO_CAMERA_SOURCE, "integrations.auto_camera_source", VENA_SETTINGS_APPLET_INTEGRATIONS},
    {VENA_SETTING_CAPTURE_FRIENDLY_NAMES, "integrations.capture.friendly_names", VENA_SETTINGS_APPLET_INTEGRATIONS},
    {VENA_SETTING_CAPTURE_DATE_NAME, "integrations.capture.date_name", VENA_SETTINGS_APPLET_INTEGRATIONS},
    {VENA_SETTING_CAPTURE_FOLDER, "integrations.capture.folder", VENA_SETTINGS_APPLET_INTEGRATIONS},
    {VENA_SETTING_HELP_GUIDE, "help.guide", VENA_SETTINGS_APPLET_HELP},
    {VENA_SETTING_DIAGNOSTIC_PHONE_CAMERA, "diagnostics.phone_camera", VENA_SETTINGS_APPLET_DIAGNOSTICS},
    {VENA_SETTING_DIAGNOSTIC_META_CAMERA, "diagnostics.meta_camera", VENA_SETTINGS_APPLET_DIAGNOSTICS},
    {VENA_SETTING_DIAGNOSTIC_MICROPHONE, "diagnostics.microphone", VENA_SETTINGS_APPLET_DIAGNOSTICS},
    {VENA_SETTING_DIAGNOSTIC_LIVE_PROVIDER, "diagnostics.live_provider", VENA_SETTINGS_APPLET_DIAGNOSTICS},
    {VENA_SETTING_LATEST_CHANGES, "changes.latest", VENA_SETTINGS_APPLET_CHANGES},
    {VENA_SETTING_APP_VERSION, "about.version", VENA_SETTINGS_APPLET_ABOUT},
    {VENA_SETTING_AUTHORS, "about.authors", VENA_SETTINGS_APPLET_ABOUT},
    {VENA_SETTING_BACKUP_DATA, "about.backup", VENA_SETTINGS_APPLET_ABOUT}
};

size_t vena_settings_applet_count(void) {
    return sizeof(APPLETS) / sizeof(APPLETS[0]);
}

int32_t vena_settings_applet_id_at(size_t index) {
    if (index >= vena_settings_applet_count()) return VENA_SETTINGS_APPLET_INVALID;
    return APPLETS[index];
}

int32_t vena_settings_applet_for_item(int32_t setting_id) {
    for (size_t index = 0; index < sizeof(SETTING_ROUTES) / sizeof(SETTING_ROUTES[0]); index++) {
        if (SETTING_ROUTES[index].setting_id == setting_id) return SETTING_ROUTES[index].applet_id;
    }
    return VENA_SETTINGS_APPLET_INVALID;
}

int32_t vena_settings_applet_for_key(const uint8_t *key_utf8, size_t key_length) {
    if (key_utf8 == NULL || key_length == 0) return VENA_SETTINGS_APPLET_INVALID;
    for (size_t index = 0; index < sizeof(SETTING_ROUTES) / sizeof(SETTING_ROUTES[0]); index++) {
        size_t expected_length = strlen(SETTING_ROUTES[index].key);
        if (key_length == expected_length
                && memcmp(key_utf8, SETTING_ROUTES[index].key, expected_length) == 0) {
            return SETTING_ROUTES[index].applet_id;
        }
    }
    return VENA_SETTINGS_APPLET_INVALID;
}
