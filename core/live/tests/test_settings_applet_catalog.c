#include "vena_settings_applet_catalog.h"

#include <assert.h>
#include <stddef.h>
#include <string.h>

int main(void) {
    static const int32_t expected_applets[] = {
        VENA_SETTINGS_APPLET_SPEECH,
        VENA_SETTINGS_APPLET_MODELS,
        VENA_SETTINGS_APPLET_SHORTCUTS,
        VENA_SETTINGS_APPLET_INTEGRATIONS,
        VENA_SETTINGS_APPLET_HELP,
        VENA_SETTINGS_APPLET_DIAGNOSTICS,
        VENA_SETTINGS_APPLET_CHANGES,
        VENA_SETTINGS_APPLET_ABOUT
    };
    assert(vena_settings_applet_count()
        == sizeof(expected_applets) / sizeof(expected_applets[0]));
    for (size_t index = 0; index < vena_settings_applet_count(); index++) {
        assert(vena_settings_applet_id_at(index) == expected_applets[index]);
    }
    assert(vena_settings_applet_id_at(8) == VENA_SETTINGS_APPLET_INVALID);

    assert(vena_settings_applet_for_item(VENA_SETTING_SPEECH_LANGUAGE)
        == VENA_SETTINGS_APPLET_SPEECH);
    assert(vena_settings_applet_for_item(VENA_SETTING_LOCAL_TTS_VOLUME)
        == VENA_SETTINGS_APPLET_SPEECH);
    assert(vena_settings_applet_for_item(VENA_SETTING_TRANSCRIPTION)
        == VENA_SETTINGS_APPLET_SPEECH);
    assert(vena_settings_applet_for_item(VENA_SETTING_MODEL_PROVIDER)
        == VENA_SETTINGS_APPLET_MODELS);
    assert(vena_settings_applet_for_item(VENA_SETTING_QWEN_WORKSPACE)
        == VENA_SETTINGS_APPLET_MODELS);
    assert(vena_settings_applet_for_item(VENA_SETTING_SHORTCUT_SHAKE)
        == VENA_SETTINGS_APPLET_SHORTCUTS);
    assert(vena_settings_applet_for_item(VENA_SETTING_META_CAMERA_QUALITY)
        == VENA_SETTINGS_APPLET_INTEGRATIONS);
    assert(vena_settings_applet_for_item(VENA_SETTING_CAPTURE_FRIENDLY_NAMES)
        == VENA_SETTINGS_APPLET_INTEGRATIONS);
    assert(vena_settings_applet_for_item(VENA_SETTING_CAPTURE_DATE_NAME)
        == VENA_SETTINGS_APPLET_INTEGRATIONS);
    assert(vena_settings_applet_for_item(VENA_SETTING_CAPTURE_FOLDER)
        == VENA_SETTINGS_APPLET_INTEGRATIONS);
    assert(vena_settings_applet_for_item(VENA_SETTING_BACKUP_DATA)
        == VENA_SETTINGS_APPLET_ABOUT);
    assert(vena_settings_applet_for_item(VENA_SETTING_HELP_GUIDE)
        == VENA_SETTINGS_APPLET_HELP);
    assert(vena_settings_applet_for_item(VENA_SETTING_DIAGNOSTIC_MICROPHONE)
        == VENA_SETTINGS_APPLET_DIAGNOSTICS);
    assert(vena_settings_applet_for_item(VENA_SETTING_LATEST_CHANGES)
        == VENA_SETTINGS_APPLET_CHANGES);
    assert(vena_settings_applet_for_item(VENA_SETTING_APP_VERSION)
        == VENA_SETTINGS_APPLET_ABOUT);
    assert(vena_settings_applet_for_item(VENA_SETTING_INVALID)
        == VENA_SETTINGS_APPLET_INVALID);
    assert(vena_settings_applet_for_item(INT32_MAX)
        == VENA_SETTINGS_APPLET_INVALID);

    static const char *const keys[] = {
        "speech.language",
        "speech.local_tts.volume",
        "models.provider",
        "models.qwen.workspace",
        "shortcuts.shake",
        "integrations.meta.camera.permission",
        "integrations.capture.friendly_names",
        "integrations.capture.date_name",
        "integrations.capture.folder",
        "help.guide",
        "diagnostics.microphone",
        "changes.latest",
        "about.version",
        "about.backup"
    };
    static const int32_t key_applets[] = {
        VENA_SETTINGS_APPLET_SPEECH,
        VENA_SETTINGS_APPLET_SPEECH,
        VENA_SETTINGS_APPLET_MODELS,
        VENA_SETTINGS_APPLET_MODELS,
        VENA_SETTINGS_APPLET_SHORTCUTS,
        VENA_SETTINGS_APPLET_INTEGRATIONS,
        VENA_SETTINGS_APPLET_INTEGRATIONS,
        VENA_SETTINGS_APPLET_INTEGRATIONS,
        VENA_SETTINGS_APPLET_INTEGRATIONS,
        VENA_SETTINGS_APPLET_HELP,
        VENA_SETTINGS_APPLET_DIAGNOSTICS,
        VENA_SETTINGS_APPLET_CHANGES,
        VENA_SETTINGS_APPLET_ABOUT,
        VENA_SETTINGS_APPLET_ABOUT
    };
    for (size_t index = 0; index < sizeof(keys) / sizeof(keys[0]); index++) {
        const char *key = keys[index];
        size_t length = strlen(key);
        assert(vena_settings_applet_for_key((const uint8_t *)key, length) == key_applets[index]);
    }
    assert(vena_settings_applet_for_key(NULL, 0) == VENA_SETTINGS_APPLET_INVALID);
    assert(vena_settings_applet_for_key((const uint8_t *)"unknown", 7)
        == VENA_SETTINGS_APPLET_INVALID);
    return 0;
}
