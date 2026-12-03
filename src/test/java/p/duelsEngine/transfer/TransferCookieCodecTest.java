package p.duelsEngine.transfer;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TransferCookieCodecTest {

    @Test
    void roundTripsExactSessionId() {
        UUID sessionId = UUID.fromString("f74f5ed4-60ce-41ec-bc73-c39a55386042");
        assertEquals(sessionId, TransferCookieCodec.decode(TransferCookieCodec.encode(sessionId)));
    }

    @Test
    void rejectsMissingTruncatedAndUnknownPayloads() {
        assertNull(TransferCookieCodec.decode(null));
        assertNull(TransferCookieCodec.decode(new byte[0]));
        assertNull(TransferCookieCodec.decode(new byte[21]));
    }
}
