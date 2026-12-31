package cl.ofertasshark.chat.notify;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import cl.ofertasshark.chat.notify.RingDecider.Recent;
import cl.ofertasshark.chat.notify.RingDecider.Show;

public class RingDeciderTest {

    private static final boolean[] BOTH = {true, false};

    /** The app has shown nothing for a while. Without a waiting match it makes no difference. */
    private static Show decide(boolean wantsRing, boolean newestSilent, boolean matchWaiting, boolean otherWaiting, Recent recent) {
        Show show = RingDecider.decide(wantsRing, newestSilent, matchWaiting, false, otherWaiting, recent);
        if (!matchWaiting) {
            assertEquals(show, RingDecider.decide(wantsRing, newestSilent, false, true, otherWaiting, recent));
        }
        return show;
    }

    // row 1
    @Test
    public void aWaitingMatchAlwaysRings() {
        for (boolean wantsRing : BOTH) {
            for (boolean newestSilent : BOTH) {
                for (boolean otherWaiting : BOTH) {
                    for (Recent recent : Recent.values()) {
                        assertEquals(Show.RING_WAITING,
                                decide(wantsRing, newestSilent, true, otherWaiting, recent));
                    }
                }
            }
        }
    }

    // row 1: Android would refuse the ring
    @Test
    public void aWaitingMatchRingsLaterWhenItIsTooSoon() {
        for (boolean wantsRing : BOTH) {
            for (boolean newestSilent : BOTH) {
                for (boolean otherWaiting : BOTH) {
                    for (Recent recent : Recent.values()) {
                        assertEquals(Show.LATER,
                                RingDecider.decide(wantsRing, newestSilent, true, true, otherWaiting, recent));
                    }
                }
            }
        }
    }

    // row 2
    @Test
    public void telegramRingsForANewestMessageOfItsOwn() {
        for (boolean otherWaiting : BOTH) {
            for (Recent recent : new Recent[]{Recent.NOTHING, Recent.OTHER, Recent.MATCH}) {
                assertEquals(Show.AS_ASKED, decide(true, false, false, otherWaiting, recent));
            }
        }
    }

    // row 3
    @Test
    public void anotherChatsMessageRingsWhenTheNewestCannot() {
        for (Recent recent : Recent.values()) {
            assertEquals(Show.RING_WAITING, decide(true, true, false, true, recent));
        }
        assertEquals(Show.RING_WAITING, decide(true, false, false, true, Recent.NEWEST_MATCH));
    }

    // row 4
    @Test
    public void aRefreshWaitsWhileAMatchRings() {
        for (Recent recent : new Recent[]{Recent.MATCH, Recent.NEWEST_MATCH}) {
            for (boolean newestSilent : BOTH) {
                for (boolean otherWaiting : BOTH) {
                    assertEquals(Show.LATER, decide(false, newestSilent, false, otherWaiting, recent));
                }
            }
        }
        assertEquals(Show.LATER, decide(true, true, false, false, Recent.MATCH));
    }

    // row 5
    @Test
    public void anythingElseIsAsAsked() {
        for (boolean wantsRing : BOTH) {
            assertEquals(Show.AS_ASKED, decide(wantsRing, true, false, false, Recent.NOTHING));
        }
        assertEquals(Show.AS_ASKED, decide(false, true, false, true, Recent.NOTHING));
        assertEquals(Show.AS_ASKED, decide(false, false, false, false, Recent.OTHER));
    }

    @Test
    public void aNewerMessageInAnotherChatCannotSwallowAMatch() {
        assertEquals(Show.RING_WAITING, decide(true, false, true, true, Recent.NOTHING));
    }

    @Test
    public void anUnreadUpdateCannotCancelARing() {
        assertEquals(Show.RING_WAITING, decide(false, false, true, false, Recent.NOTHING));
    }

    @Test
    public void aMatchDoesNotRingTwice() {
        assertEquals(Show.LATER, decide(true, false, false, false, Recent.NEWEST_MATCH));
    }

    @Test
    public void aNonMatchCannotSilenceAPersonalMessage() {
        assertEquals(Show.RING_WAITING, decide(true, true, false, true, Recent.NOTHING));
    }

    @Test
    public void aNonMatchCannotCutAPersonalMessagesRing() {
        for (boolean wantsRing : BOTH) {
            assertEquals(Show.LATER, decide(wantsRing, true, false, false, Recent.OTHER));
        }
    }

    @Test
    public void withoutStatesTelegramDecides() {
        for (boolean wantsRing : BOTH) {
            for (boolean otherWaiting : BOTH) {
                for (Recent recent : new Recent[]{Recent.NOTHING, Recent.OTHER}) {
                    assertEquals(Show.AS_ASKED, decide(wantsRing, false, false, otherWaiting, recent));
                }
            }
        }
    }
}
