package p.duelsEngine.transfer;

import java.nio.ByteBuffer;
import java.util.UUID;

/** Formato compacto y validado para identificar exactamente el handoff en el cliente. */
final class TransferCookieCodec {

    private static final int MAGIC = 0x4455454C; // "DUEL"
    private static final byte VERSION = 1;
    private static final int LENGTH = Integer.BYTES + 1 + Long.BYTES * 2;

    private TransferCookieCodec() {}

    static byte[] encode(UUID sessionId) {
        return ByteBuffer.allocate(LENGTH)
                .putInt(MAGIC)
                .put(VERSION)
                .putLong(sessionId.getMostSignificantBits())
                .putLong(sessionId.getLeastSignificantBits())
                .array();
    }

    static UUID decode(byte[] payload) {
        if (payload == null || payload.length != LENGTH) return null;
        ByteBuffer buffer = ByteBuffer.wrap(payload);
        if (buffer.getInt() != MAGIC || buffer.get() != VERSION) return null;
        return new UUID(buffer.getLong(), buffer.getLong());
    }
}
