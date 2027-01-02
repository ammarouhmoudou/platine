package app.classic;

/**
 * Tells when the Y1's USB storage screen has been left for the Y1's own menu. Better-Y draws that screen inside its own
 * app, on top of its menu, so Menu there ends in a menu that has no way back to Platine. CableIn asks what is on
 * screen, this says when to come back.
 */
final class UsbScreen {
    private static final String Y1 = "com.innioasis.y1";
    private static final String SCREEN = Y1 + ".activity.IppUsbActivity";
    private static final String SAVER = Y1 + ".activity.IppSaverActivity";    // can cover the USB screen: not left yet

    private boolean seen;

    /**
     * What is on screen now, asked again and again. true = the USB screen was there and the Y1's menu has taken its
     * place: come back, once. Never while the computer has the storage (shared). The Y1's menu without the USB screen
     * before it stays: somebody opened it.
     */
    boolean left(String app, String screen, boolean shared) {
        if (!Y1.equals(app)) {
            if (!"android".equals(app)) seen = false;         // a question of the system can lie over it; any other app ends it
            return false;
        }
        if (SCREEN.equals(screen)) seen = true;
        if (!seen || shared || SCREEN.equals(screen) || SAVER.equals(screen)) return false;
        seen = false;
        return true;
    }
}
