package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.protocol.payload.CounterStopSuccessS2C;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CounterStopSoundPayloadTest {
	@Test
	void successEventRoundTripsItsAuthorityIdentityAndSequence() {
		CounterStopSuccessS2C event = new CounterStopSuccessS2C(7L, 9L, 0L);
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			CounterStopSuccessS2C.CODEC.encode(buffer, event);
			assertEquals(event, CounterStopSuccessS2C.CODEC.decode(buffer));
		} finally {
			buffer.release();
		}
	}

	@Test
	void constructorRejectsInvalidAuthorityOrSequence() {
		assertThrows(IllegalArgumentException.class,
				() -> new CounterStopSuccessS2C(0L, 1L, 0L));
		assertThrows(IllegalArgumentException.class,
				() -> new CounterStopSuccessS2C(1L, 0L, 0L));
		assertThrows(IllegalArgumentException.class,
				() -> new CounterStopSuccessS2C(1L, 1L, -1L));
	}
}
