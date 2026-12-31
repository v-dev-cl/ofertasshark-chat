package cl.ofertasshark.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;
import org.telegram.messenger.R;

public class OwnTextsTest {

    @Test
    public void theTextsThatNameThisAppAreOurs() {
        assertEquals("OfertasShark Chat (no oficial)", OwnTexts.of(R.string.AppName, "Telegram"));
        assertEquals("OfertasShark Chat (no oficial)", OwnTexts.of(R.string.AppNameBeta, "Telegram Beta"));
        assertEquals("Actualiza OfertasShark Chat", OwnTexts.of(R.string.UpdateTelegram, "Actualizar Telegram"));
    }

    @Test
    public void theVersionKeepsItsPlaceholder() {
        String version = OwnTexts.of(R.string.TelegramVersion, "Telegram para Android %1$s");
        assertEquals("OfertasShark Chat %1$s\nBasada en Telegram para Android", version);
        assertEquals("OfertasShark Chat v13.4.6\nBasada en Telegram para Android", String.format(version, "v13.4.6"));
    }

    @Test
    public void aRequestForAPermissionNamesTheAppThatAsks() {
        assertEquals("OfertasShark Chat necesita acceso a tu ubicación.",
                OwnTexts.of(R.string.PermissionNoLocation, "Telegram necesita acceso a tu ubicación."));
        assertEquals("**OfertasShark Chat** needs camera access.",
                OwnTexts.of(R.string.PermissionNoCameraWithHint, "**Telegram** needs camera access."));
        assertEquals("Permite que OfertasShark Chat te envíe notificaciones.",
                OwnTexts.of(R.string.NotificationsPermissionAlertSubtitle, "Permite que Telegram te envíe notificaciones."));
        assertEquals("OfertasShark Chat", OwnTexts.of(R.string.NotificationHiddenName, "Telegram"));
        assertEquals("OfertasShark Chat", OwnTexts.of(R.string.NotificationHiddenChatName, "Telegram"));
        assertEquals("Actualizar OfertasShark Chat", OwnTexts.of(R.string.AppUpdate, "Actualizar Telegram"));
        assertEquals("OfertasShark Chat bloqueado", OwnTexts.of(R.string.AppLocked, "Telegram bloqueado"));
    }

    // the login code really does arrive in the Telegram app, and Premium really is Telegram's
    @Test
    public void everyOtherTextStays() {
        String code = "Hemos enviado el código a la app de **Telegram** en tu otro dispositivo.";
        assertEquals(code, OwnTexts.of(R.string.SentAppCode, code));
        assertEquals("Telegram Premium", OwnTexts.of(R.string.TelegramPremium, "Telegram Premium"));
        assertEquals("Telegram", OwnTexts.of(0, "Telegram"));
        assertNull(OwnTexts.of(R.string.SentAppCode, null));
        assertNull(OwnTexts.of(R.string.PermissionNoLocation, null));
    }

    // Telegram adds texts with every version; a new request for a permission must not slip through
    @Test
    public void noPermissionTextIsForgotten() throws Exception {
        for (java.lang.reflect.Field field : R.string.class.getFields()) {
            if (field.getName().startsWith("Permission")) {
                assertEquals(field.getName(), "OfertasShark Chat", OwnTexts.of(field.getInt(null), "Telegram"));
            }
        }
    }
}
