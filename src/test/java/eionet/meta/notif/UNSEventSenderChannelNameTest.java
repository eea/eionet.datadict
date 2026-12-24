package eionet.meta.notif;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Unit tests for the "no UNS channel name configured" switch of {@link UNSEventSender}.
 */
public class UNSEventSenderChannelNameTest {

    /** A sender whose configured channel name is given by the test, so no Spring context is needed. */
    private static UNSEventSender senderWithChannel(final String channelName) {
        return new UNSEventSender() {
            @Override
            protected String getChannelName() {
                return channelName;
            }
        };
    }

    @Test
    public void sendingIsDisabledWhenChannelNameIsNull() {
        assertTrue(senderWithChannel(null).isSendingDisabled());
    }

    @Test
    public void sendingIsDisabledWhenChannelNameIsEmpty() {
        assertTrue(senderWithChannel("").isSendingDisabled());
    }

    @Test
    public void sendingIsDisabledWhenChannelNameIsOnlyWhitespace() {
        assertTrue(senderWithChannel("   ").isSendingDisabled());
    }
}
