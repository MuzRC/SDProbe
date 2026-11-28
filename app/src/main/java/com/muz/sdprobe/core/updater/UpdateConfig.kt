package com.muz.sdprobe.core.updater

object UpdateConfig {
    const val REPO_OWNER = "MuzRC"
    const val REPO_NAME = "SDProbe"
    const val VERSION_JSON_URL =
        "https://raw.githubusercontent.com/$REPO_OWNER/$REPO_NAME/main/version.json"

    const val UPDATE_DIR_NAME = "updates"
    const val PART_FILE_NAME = "sdprobe_update.apk.part"
    const val FINAL_APK_NAME = "sdprobe_update.apk"

    const val NOTIFICATION_CHANNEL_ID = "sdprobe_updater_channel"
    const val NOTIFICATION_ID_PROGRESS = 2101
    const val NOTIFICATION_ID_COMPLETE = 2102

    const val EXTRA_OPEN_UPDATE_DIALOG = "com.muz.sdprobe.OPEN_UPDATE_DIALOG"
    const val EXTRA_AUTO_INSTALL_READY = "com.muz.sdprobe.AUTO_INSTALL_READY"
}
