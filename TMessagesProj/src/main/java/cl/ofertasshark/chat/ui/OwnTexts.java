package cl.ofertasshark.chat.ui;

import org.telegram.messenger.R;

import java.util.Arrays;

/** The texts that must not call this app Telegram, whatever Telegram's servers send. All others stay as they are. */
public final class OwnTexts {

    private static final String NAME = "OfertasShark Chat";

    /** Texts about this app itself: the word "Telegram" in them becomes our name. */
    private static final int[] ABOUT_THIS_APP = {
            R.string.ContactsPermissionAlert, R.string.NotificationsPermissionAlertSubtitle,
            R.string.QRCodePermissionNoCameraWithHint, R.string.AllowReadCall, R.string.AllowReadCallAndLog,
            R.string.AllowReadCallLog, R.string.AllowFillNumber, R.string.VoipNeedMicPermissionWithHint,
            R.string.VoipNeedMicCameraPermissionWithHint, R.string.VoipNeedCameraPermission,
            R.string.NotificationHiddenName, R.string.NotificationHiddenChatName, R.string.UpdateAppAlert,
            R.string.AppUpdate, R.string.AppLocked, R.string.StorageUsageTelegram, R.string.StorageUsageTelegramLess,
            // the SIM check of 13.5.0
            R.string.SimBindText, R.string.SimBindSecondaryText, R.string.SimBindWaitingSms, R.string.SimBindSuggestText,
            R.string.SimBindStrongPrimary, R.string.SimBindPermissionText, R.string.SimLoginPermission,
            R.string.SimLoginUnsupported,
            // every text that starts with "Permission"; OwnTextsTest finds a missing one
            R.string.PermissionStorageWithHint, R.string.PermissionNoAudioWithHint,
            R.string.PermissionNoBluetoothWithHint, R.string.PermissionNoAudioVideoWithHint,
            R.string.PermissionNoCameraWithHint, R.string.PermissionNoCameraMicVideo, R.string.PermissionNoLocation,
            R.string.PermissionNoLocationStory, R.string.PermissionNoLocationFriends,
            R.string.PermissionNoLocationNavigation, R.string.PermissionNoContactsSharing,
            R.string.PermissionNoContactsSaving, R.string.PermissionNoStorageAvatar,
            R.string.PermissionNoAudioStorageStory, R.string.PermissionDrawAboveOtherApps,
            R.string.PermissionDrawAboveOtherAppsGroupCall, R.string.PermissionOpenSettings,
            R.string.PermissionXiaomiLockscreen, R.string.PermissionFSILockscreen,
            R.string.PermissionBackgroundLocation, R.string.PermissionDrawAboveOtherAppsTitle,
            R.string.PermissionDrawAboveOtherAppsGroupCallTitle
    };

    static {
        Arrays.sort(ABOUT_THIS_APP);
    }

    private OwnTexts() {
    }

    /** @param value may be null, and then stays null */
    public static String of(int res, String value) {
        if (value == null || res == 0) {
            return value;
        }
        if (res == R.string.AppName || res == R.string.AppNameBeta) {
            return NAME + " (no oficial)";
        }
        if (res == R.string.TelegramVersion) {
            return NAME + " %1$s\nBasada en Telegram para Android";
        }
        if (res == R.string.UpdateTelegram) {
            return "Actualiza " + NAME;
        }
        return Arrays.binarySearch(ABOUT_THIS_APP, res) >= 0 ? value.replace("Telegram", NAME) : value;
    }
}
