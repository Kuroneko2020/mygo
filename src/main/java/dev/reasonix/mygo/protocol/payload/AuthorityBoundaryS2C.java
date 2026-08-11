package dev.reasonix.mygo.protocol.payload;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Announces that retained client prediction must be discarded before new snapshots arrive. */
public record AuthorityBoundaryS2C(
		long configRevision,
		long authorityEpoch,
		long sessionSeed,
		long initialActionId
) implements CustomPacketPayload {
	public static final Type<AuthorityBoundaryS2C> TYPE =
			new Type<>(MyGo.id("authority_boundary"));
	public static final StreamCodec<FriendlyByteBuf, AuthorityBoundaryS2C> CODEC =
			CustomPacketPayload.codec(AuthorityBoundaryS2C::write, AuthorityBoundaryS2C::read);

	public AuthorityBoundaryS2C {
		if (configRevision <= 0L) {
			throw new IllegalArgumentException("configRevision must be positive");
		}
		if (authorityEpoch <= 0L) {
			throw new IllegalArgumentException("authorityEpoch must be positive");
		}
		if (initialActionId != MyGoProtocol.INITIAL_ACTION_ID) {
			throw new IllegalArgumentException("initialActionId must be zero");
		}
	}

	private void write(FriendlyByteBuf output) {
		output.writeVarLong(configRevision);
		output.writeVarLong(authorityEpoch);
		output.writeLong(sessionSeed);
		output.writeVarLong(initialActionId);
	}

	private static AuthorityBoundaryS2C read(FriendlyByteBuf input) {
		return new AuthorityBoundaryS2C(
				input.readVarLong(),
				input.readVarLong(),
				input.readLong(),
				input.readVarLong()
		);
	}

	@Override
	public Type<AuthorityBoundaryS2C> type() {
		return TYPE;
	}
}
