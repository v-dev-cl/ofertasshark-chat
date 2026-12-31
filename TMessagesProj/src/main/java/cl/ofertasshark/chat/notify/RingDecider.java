package cl.ofertasshark.chat.notify;

/** Whether a notification rings, is left to Telegram or waits. The first rule that fits applies. */
public final class RingDecider {

    public enum Show { AS_ASKED, RING_WAITING, LATER }

    /** What rang in the last 5 seconds and is still listed. */
    public enum Recent { NOTHING, OTHER, MATCH, NEWEST_MATCH }

    /**
     * @param wantsRing    Telegram's notifyAboutLast
     * @param newestSilent the first message in pushMessages is SILENT
     * @param matchWaiting a listed message is WAITING
     * @param tooSoon      the app showed something less than QUIET_MS ago
     * @param otherWaiting delayedPushMessages holds a listed message with no state
     */
    static Show decide(boolean wantsRing, boolean newestSilent, boolean matchWaiting, boolean tooSoon,
                       boolean otherWaiting, Recent recent) {
        if (matchWaiting) {
            return tooSoon ? Show.LATER : Show.RING_WAITING;
        }
        if (wantsRing && !newestSilent && recent != Recent.NEWEST_MATCH) {
            return Show.AS_ASKED;
        }
        if (wantsRing && otherWaiting) {
            return Show.RING_WAITING;
        }
        // a silent refresh would cut the sound
        if (recent == Recent.MATCH || recent == Recent.NEWEST_MATCH || recent == Recent.OTHER && newestSilent) {
            return Show.LATER;
        }
        return Show.AS_ASKED;
    }
}
