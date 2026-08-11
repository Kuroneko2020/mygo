package dev.reasonix.mygo.protocol.payload;

import dev.reasonix.mygo.MyGo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** One server-authoritative counter-stop success within an authority epoch. */
public record CounterStopSuccessS2C(
		long configRevision,
		long authorityEpoch,
		long successSequence
) implements CustomPacketPayload {
	public static final Type<CounterStopSuccessS2C> TYPE =
			new Type<>(MyGo.id("counter_stop_success"));
	public static final StreamCodec<FriendlyByteBuf, CounterStopSuccessS2C> CODEC =
			CustomPacketPayload.codec(CounterStopSuccessS2C::write, CounterStopSuccessS2C::read);

	public CounterStopSuccessS2C {
		if (configRevision <= 0L || authorityEpoch <= 0L) {
			throw new IllegalArgumentException("revision and epoch must be positive");
		}
		if (successSequence < 0L) {
			throw new IllegalArgumentException("successSequence must not be negative");
		}
	}

	private void write(FriendlyByteBuf output) {
		output.writeVarLong(configRevision);
		output.writeVarLong(authorityEpoch);
		output.writeVarLong(successSequence);
	}

	private static CounterStopSuccessS2C read(FriendlyByteBuf input) {
		return new CounterStopSuccessS2C(
				input.readVarLong(),
				input.readVarLong(),
				input.readVarLong()
		);
	}

	@Override
	public Type<CounterStopSuccessS2C> type() {
		return TYPE;
	}
}
