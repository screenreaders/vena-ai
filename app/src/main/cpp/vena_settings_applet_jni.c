#include <jni.h>
#include <stdint.h>
#include "../../../../core/live/include/vena_settings_applet_catalog.h"

JNIEXPORT jint JNICALL
Java_pl_proactivelive_app_MainActivity_nativeAppletCount(JNIEnv *env, jclass type) {
    (void)env; (void)type;
    return (jint)vena_settings_applet_count();
}

JNIEXPORT jint JNICALL
Java_pl_proactivelive_app_MainActivity_nativeAppletIdAt(JNIEnv *env, jclass type, jint index) {
    (void)env; (void)type;
    if (index < 0) return 0;
    return (jint)vena_settings_applet_id_at((size_t)index);
}

JNIEXPORT jint JNICALL
Java_pl_proactivelive_app_MainActivity_nativeAppletForItem(JNIEnv *env, jclass type, jint item) {
    (void)env; (void)type;
    return (jint)vena_settings_applet_for_item((int32_t)item);
}
