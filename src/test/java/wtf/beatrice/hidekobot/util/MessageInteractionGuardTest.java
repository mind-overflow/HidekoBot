package wtf.beatrice.hidekobot.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MessageInteractionGuardTest
{
    @Test
    void repeatedReleaseCannotUnlockANewerActionForTheSameMessage()
    {
        var first = MessageInteractionGuard.tryAcquire("repeat");
        assertNotNull(first);
        first.close();
        try (var second = MessageInteractionGuard.tryAcquire("repeat"))
        {
            assertNotNull(second);
            first.close();
            assertNull(MessageInteractionGuard.tryAcquire("repeat"));
        }
    }
}
