#include <jni.h>
#include <stdint.h>
#include <string.h>
#include <stdio.h>
#include "../../../../core/live/include/vena_live_provider_catalog.h"

JNIEXPORT jint JNICALL
Java_pl_proactivelive_app_LiveProviderCatalogNative_count(JNIEnv *env, jclass type) {
    (void)env; (void)type;
    return (jint)vena_live_provider_count();
}

JNIEXPORT jint JNICALL
Java_pl_proactivelive_app_LiveProviderCatalogNative_idAt(JNIEnv *env, jclass type, jint index) {
    (void)env; (void)type;
    if (index < 0) return VENA_LIVE_PROVIDER_INVALID;
    return (jint)vena_live_provider_id_at((size_t)index);
}

static jstring copy_text(JNIEnv *env, const char *text) {
    return (*env)->NewStringUTF(env, text == NULL ? "" : text);
}

JNIEXPORT jobjectArray JNICALL
Java_pl_proactivelive_app_LiveProviderCatalogNative_descriptor(JNIEnv *env, jclass type, jint provider_id) {
    (void)type;
    vena_live_provider_descriptor descriptor;
    if (!vena_live_provider_get(provider_id, &descriptor)) return NULL;
    jclass string_class = (*env)->FindClass(env, "java/lang/String");
    if (string_class == NULL) return NULL;
    jobjectArray result = (*env)->NewObjectArray(env, 4, string_class, NULL);
    if (result == NULL) return NULL;
    (*env)->SetObjectArrayElement(env, result, 0, copy_text(env, descriptor.provider_key));
    (*env)->SetObjectArrayElement(env, result, 1, copy_text(env, descriptor.display_name));
    (*env)->SetObjectArrayElement(env, result, 2, copy_text(env, descriptor.fixed_model_id));
    char metadata[48];
    (void)snprintf(metadata, sizeof(metadata), "%u:%u", descriptor.capabilities, descriptor.required_fields);
    (*env)->SetObjectArrayElement(env, result, 3, copy_text(env, metadata));
    return result;
}

JNIEXPORT jint JNICALL
Java_pl_proactivelive_app_LiveProviderCatalogNative_forModel(JNIEnv *env, jclass type, jbyteArray model) {
    (void)type;
    if (model == NULL) return VENA_LIVE_PROVIDER_INVALID;
    jsize length = (*env)->GetArrayLength(env, model);
    jbyte *bytes = (*env)->GetByteArrayElements(env, model, NULL);
    if (bytes == NULL) return VENA_LIVE_PROVIDER_INVALID;
    jint result = (jint)vena_live_provider_for_model((const uint8_t *)bytes, (size_t)length);
    (*env)->ReleaseByteArrayElements(env, model, bytes, JNI_ABORT);
    return result;
}

JNIEXPORT jboolean JNICALL
Java_pl_proactivelive_app_LiveProviderCatalogNative_modelSupported(JNIEnv *env, jclass type,
        jint provider_id, jbyteArray model) {
    (void)type;
    if (model == NULL) return JNI_FALSE;
    jsize length = (*env)->GetArrayLength(env, model);
    jbyte *bytes = (*env)->GetByteArrayElements(env, model, NULL);
    if (bytes == NULL) return JNI_FALSE;
    jboolean result = vena_live_provider_model_supported(provider_id, (const uint8_t *)bytes,
            (size_t)length) ? JNI_TRUE : JNI_FALSE;
    (*env)->ReleaseByteArrayElements(env, model, bytes, JNI_ABORT);
    return result;
}

JNIEXPORT jint JNICALL
Java_pl_proactivelive_app_LiveProviderCatalogNative_checkStart(JNIEnv *env, jclass type,
        jint provider_id, jbyteArray model, jboolean has_api_key, jboolean has_broker,
        jboolean has_region, jboolean has_workspace) {
    (void)type;
    jsize length = model == NULL ? 0 : (*env)->GetArrayLength(env, model);
    jbyte *bytes = NULL;
    if (model != NULL && length > 0) {
        bytes = (*env)->GetByteArrayElements(env, model, NULL);
        if (bytes == NULL) return VENA_LIVE_START_MODEL_MISMATCH;
    }
    uint32_t facts = 0;
    if (has_api_key == JNI_TRUE) facts |= VENA_LIVE_RUNTIME_HAS_API_KEY;
    if (has_broker == JNI_TRUE) facts |= VENA_LIVE_RUNTIME_HAS_BROKER;
    if (has_region == JNI_TRUE) facts |= VENA_LIVE_RUNTIME_HAS_REGION;
    if (has_workspace == JNI_TRUE) facts |= VENA_LIVE_RUNTIME_HAS_WORKSPACE;
    jint result = (jint)vena_live_provider_check_start(provider_id,
            (const uint8_t *)bytes, (size_t)length, facts);
    if (bytes != NULL) (*env)->ReleaseByteArrayElements(env, model, bytes, JNI_ABORT);
    return result;
}
