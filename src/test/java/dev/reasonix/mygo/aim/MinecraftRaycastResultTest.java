package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeHitKind;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinecraftRaycastResultTest {
	@BeforeAll
	static void bootstrapMinecraftRegistries() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void entityResultPreservesRawEntityAndFingerprint() {
		UUID uuid = UUID.fromString("2c50f6a5-76e4-4f8b-bce2-a9d989d6fe31");
		Entity entity = markerWithUuid(uuid);
		Vec3 location = new Vec3(1.25, 2.5, -3.75);
		EntityHitResult rawHit = new EntityHitResult(entity, location);
		AimProbeHit fingerprint = AimProbeHit.entity(
				uuid,
				location.x,
				location.y,
				location.z
		);

		MinecraftRaycastResult.EntityHit result = assertInstanceOf(
				MinecraftRaycastResult.EntityHit.class,
				MinecraftRaycastResult.of(rawHit, fingerprint)
		);

		assertSame(rawHit, result.rawHit());
		assertSame(entity, result.rawHit().getEntity());
		assertSame(fingerprint, result.fingerprint());
	}

	@Test
	void blockResultPreservesRawHitAndRegion() {
		Vec3 location = new Vec3(10.25, 64.75, -4.0);
		BlockPos position = new BlockPos(10, 64, -4);
		BlockHitResult rawHit = new BlockHitResult(
				location,
				Direction.NORTH,
				position,
				false
		);
		AimProbeHit fingerprint = AimProbeHit.block(
				position.getX(),
				position.getY(),
				position.getZ(),
				AimProbeFace.NORTH,
				location.x,
				location.y,
				location.z,
				AimProbeRegionStatus.OUTSIDE
		);

		MinecraftRaycastResult.BlockHit result = assertInstanceOf(
				MinecraftRaycastResult.BlockHit.class,
				MinecraftRaycastResult.of(rawHit, fingerprint)
		);

		assertSame(rawHit, result.rawHit());
		assertSame(fingerprint, result.fingerprint());
		assertEquals(
				AimProbeRegionStatus.OUTSIDE,
				result.fingerprint().regionStatus()
		);
	}

	@Test
	void strictRangeMissRemainsTypedAndKeepsIntersection() {
		Vec3 location = new Vec3(0.0, 0.0, 4.0);
		BlockHitResult selected = new BlockHitResult(
				location,
				Direction.NORTH,
				new BlockPos(0, 0, 4),
				false
		);
		BlockHitResult strictMiss = assertInstanceOf(
				BlockHitResult.class,
				MinecraftHiddenRaycaster.filterHitResult(
						selected,
						Vec3.ZERO,
						4.0
				)
		);
		AimProbeHit fingerprint = AimProbeHit.miss(
				location.x,
				location.y,
				location.z
		);

		MinecraftRaycastResult.Miss result = assertInstanceOf(
				MinecraftRaycastResult.Miss.class,
				MinecraftRaycastResult.of(strictMiss, fingerprint)
		);

		assertEquals(HitResult.Type.MISS, result.rawHit().getType());
		assertEquals(location, result.rawHit().getLocation());
		assertSame(fingerprint, result.fingerprint());
	}

	@Test
	void worldBorderAndInsideStateRemainOnRawBlockHit() {
		Vec3 borderLocation = new Vec3(32.0, 70.0, 8.5);
		BlockPos borderPosition = new BlockPos(31, 70, 8);
		BlockHitResult borderHit = new BlockHitResult(
				borderLocation,
				Direction.EAST,
				borderPosition,
				false,
				true
		);
		MinecraftRaycastResult.BlockHit border = assertInstanceOf(
				MinecraftRaycastResult.BlockHit.class,
				MinecraftRaycastResult.of(
						borderHit,
						AimProbeHit.worldBorder(
								borderPosition.getX(),
								borderPosition.getY(),
								borderPosition.getZ(),
								AimProbeFace.EAST,
								borderLocation.x,
								borderLocation.y,
								borderLocation.z
						)
				)
		);
		assertTrue(border.rawHit().isWorldBorderHit());
		assertEquals(AimProbeHitKind.WORLD_BORDER, border.fingerprint().kind());

		Vec3 insideLocation = new Vec3(2.5, 40.5, 2.5);
		BlockPos insidePosition = new BlockPos(2, 40, 2);
		BlockHitResult insideHit = new BlockHitResult(
				insideLocation,
				Direction.UP,
				insidePosition,
				true
		);
		MinecraftRaycastResult.BlockHit inside = assertInstanceOf(
				MinecraftRaycastResult.BlockHit.class,
				MinecraftRaycastResult.of(
						insideHit,
						blockFingerprint(
								insidePosition,
								AimProbeFace.UP,
								insideLocation,
								AimProbeRegionStatus.UNRESOLVED_FALLBACK
						)
				)
		);
		assertTrue(inside.rawHit().isInside());
		assertEquals(
				AimProbeRegionStatus.UNRESOLVED_FALLBACK,
				inside.fingerprint().regionStatus()
		);
	}

	@Test
	void rejectsRawAndFingerprintDisagreement() {
		Vec3 location = new Vec3(1.0, 2.0, 3.0);
		BlockPos position = new BlockPos(1, 2, 3);
		BlockHitResult blockHit = new BlockHitResult(
				location,
				Direction.NORTH,
				position,
				false
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> MinecraftRaycastResult.of(
						blockHit,
						blockFingerprint(
								position,
								AimProbeFace.SOUTH,
								location,
								AimProbeRegionStatus.ACCEPTED
						)
				)
		);

		BlockHitResult insideHit = new BlockHitResult(
				location,
				Direction.NORTH,
				position,
				true
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> MinecraftRaycastResult.of(
						insideHit,
						blockFingerprint(
								position,
								AimProbeFace.NORTH,
								location,
								AimProbeRegionStatus.ACCEPTED
						)
				)
		);

		UUID uuid = UUID.fromString("514ec7ce-2424-49ae-b621-e2037e70a3cc");
		EntityHitResult entityHit = new EntityHitResult(
				markerWithUuid(uuid),
				location
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> MinecraftRaycastResult.of(
						entityHit,
						AimProbeHit.entity(
								UUID.fromString("e84bd359-94a1-4707-8158-12294e46dc78"),
								location.x,
								location.y,
								location.z
						)
				)
		);
	}

	private static AimProbeHit blockFingerprint(
			BlockPos position,
			AimProbeFace face,
			Vec3 location,
			AimProbeRegionStatus regionStatus
	) {
		return AimProbeHit.block(
				position.getX(),
				position.getY(),
				position.getZ(),
				face,
				location.x,
				location.y,
				location.z,
				regionStatus
		);
	}

	private static Entity markerWithUuid(UUID uuid) {
		try {
			Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
			Field instanceField = unsafeClass.getDeclaredField("theUnsafe");
			instanceField.setAccessible(true);
			Object unsafe = instanceField.get(null);
			Method allocateInstance = unsafeClass.getMethod(
					"allocateInstance",
					Class.class
			);
			Entity entity = (Entity) allocateInstance.invoke(unsafe, Marker.class);
			entity.setUUID(uuid);
			return entity;
		} catch (ReflectiveOperationException failure) {
			throw new AssertionError("Unable to allocate a constructor-free test entity", failure);
		}
	}
}
