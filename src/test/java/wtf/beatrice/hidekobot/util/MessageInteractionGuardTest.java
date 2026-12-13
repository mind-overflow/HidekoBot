package wtf.beatrice.hidekobot.util;

import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.util.MessageInteractionGuard.Lease;

import static org.junit.jupiter.api.Assertions.*;

class MessageInteractionGuardTest
{
    @Test
    void repeatedReleaseCannotUnlockANewerActionForTheSameMessage()
    {
        Lease first = MessageInteractionGuard.tryAcquire("repeat");
        assertNotNull(first);
        first.close();
        try (Lease second = MessageInteractionGuard.tryAcquire("repeat"))
        {
            assertNotNull(second);
            first.close();
            assertNull(MessageInteractionGuard.tryAcquire("repeat"));
        }
    }
}
