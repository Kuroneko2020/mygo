package dev.reasonix.mygo.client;

import dev.reasonix.mygo.accuracy.CrosshairGapMath;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.config.ClientAppearanceConfig;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.level.GameType;
import org.joml.Matrix4f;

final class VanillaSpreadCrosshair {
	private static final Identifier CROSSHAIR =
			Identifier.withDefaultNamespace("hud/crosshair");
	private static final Identifier ATTACK_INDICATOR_FULL =
			Identifier.withDefaultNamespace("hud/crosshair_attack_indicator_full");
	private static final Identifier ATTACK_INDICATOR_BACKGROUND =
			Identifier.withDefaultNamespace("hud/crosshair_attack_indicator_background");
	private static final Identifier ATTACK_INDICATOR_PROGRESS =
			Identifier.withDefaultNamespace("hud/crosshair_attack_indicator_progress");

	private VanillaSpreadCrosshair() {
	}

	static void register(
			ClientAccuracyController accuracy,
			ClientRuntimeState runtime
	) {
		HudElementRegistry.replaceElement(
				VanillaHudElements.CROSSHAIR,
				original -> (graphics, deltaTracker) -> {
					Minecraft client = Minecraft.getInstance();
					ClientAppearanceConfig appearance = runtime.view().appearance();

					if (mustUseVanilla(client, appearance)) {
						original.extractRenderState(graphics, deltaTracker);
						return;
					}
					if (!appearance.vanillaCrosshairDynamicSpreadEnabled()) {
						drawCrosshair(
								graphics,
								new CrosshairGapMath.ProjectedGap(0, 0),
								appearance.centerDotEnabled()
						);
						drawAttackIndicator(graphics, client);
						return;
					}

					Matrix4f projection = client.gameRenderer
							.gameRenderState()
							.levelRenderState
							.cameraRenderState
							.projectionMatrix;

					if (!hasUsableProjection(projection)) {
						original.extractRenderState(graphics, deltaTracker);
						return;
					}

					CrosshairGapMath.ProjectedGap gap = CrosshairGapMath.project(
							accuracy.computation().totalSlope(),
							Math.abs(projection.m00()),
							Math.abs(projection.m11()),
							graphics.guiWidth(),
							graphics.guiHeight()
					);
					drawCrosshair(graphics, gap, appearance.centerDotEnabled());
					drawAttackIndicator(graphics, client);
				}
		);
	}

	private static boolean mustUseVanilla(
			Minecraft client,
			ClientAppearanceConfig appearance
	) {
		return !appearance.appearanceEnabled()
				|| appearance.csCrosshairEnabled()
				|| client.player == null
				|| client.gameMode == null
				|| !client.options.getCameraType().isFirstPerson()
				|| client.gameMode.getPlayerMode() == GameType.SPECTATOR
				|| client.debugEntries.isCurrentlyEnabled(
						DebugScreenEntries.THREE_DIMENSIONAL_CROSSHAIR
				);
	}

	private static boolean hasUsableProjection(Matrix4f projection) {
		return projection != null
				&& Float.isFinite(projection.m00())
				&& Float.isFinite(projection.m11())
				&& projection.m00() != 0.0F
				&& projection.m11() != 0.0F;
	}

	private static void drawCrosshair(
			GuiGraphicsExtractor graphics,
			CrosshairGapMath.ProjectedGap gap,
			boolean drawCenterPoint
	) {
		int centerX = (graphics.guiWidth() - 15) / 2 + 7;
		int centerY = (graphics.guiHeight() - 15) / 2 + 7;
		int horizontalGap = gap.horizontalPixels();
		int verticalGap = gap.verticalPixels();

		graphics.nextStratum();
		graphics.blitSprite(
				RenderPipelines.CROSSHAIR,
				CROSSHAIR,
				15,
				15,
				3,
				7,
				centerX - horizontalGap - 4,
				centerY,
				4,
				1
		);
		graphics.blitSprite(
				RenderPipelines.CROSSHAIR,
				CROSSHAIR,
				15,
				15,
				8,
				7,
				centerX + horizontalGap + 1,
				centerY,
				4,
				1
		);
		graphics.blitSprite(
				RenderPipelines.CROSSHAIR,
				CROSSHAIR,
				15,
				15,
				7,
				3,
				centerX,
				centerY - verticalGap - 4,
				1,
				4
		);
		graphics.blitSprite(
				RenderPipelines.CROSSHAIR,
				CROSSHAIR,
				15,
				15,
				7,
				8,
				centerX,
				centerY + verticalGap + 1,
				1,
				4
		);

		if (drawCenterPoint) {
			graphics.blitSprite(
					RenderPipelines.CROSSHAIR,
					CROSSHAIR,
					15,
					15,
					7,
					7,
					centerX,
					centerY,
					1,
					1
			);
		}
	}

	private static void drawAttackIndicator(
			GuiGraphicsExtractor graphics,
			Minecraft client
	) {
		if (client.options.attackIndicator().get() != AttackIndicatorStatus.CROSSHAIR) {
			return;
		}

		float attackStrength = client.player.getAttackStrengthScale(0.0F);
		boolean fullyChargedTarget = false;

		if (client.crosshairPickEntity instanceof LivingEntity target
				&& attackStrength >= 1.0F) {
			fullyChargedTarget = client.player.getCurrentItemAttackStrengthDelay() > 5.0F
					&& target.isAlive();
			AttackRange attackRange = client.player.getActiveItem().get(DataComponents.ATTACK_RANGE);

			if (fullyChargedTarget
					&& attackRange != null
					&& client.hitResult != null) {
				fullyChargedTarget = attackRange.isInRange(
						client.player,
						client.hitResult.getLocation()
				);
			}
		}

		int x = graphics.guiWidth() / 2 - 8;
		int y = graphics.guiHeight() / 2 + 9;

		if (fullyChargedTarget) {
			graphics.blitSprite(
					RenderPipelines.CROSSHAIR,
					ATTACK_INDICATOR_FULL,
					x,
					y,
					16,
					16
			);
		} else if (attackStrength < 1.0F) {
			int progressWidth = (int) (attackStrength * 17.0F);
			graphics.blitSprite(
					RenderPipelines.CROSSHAIR,
					ATTACK_INDICATOR_BACKGROUND,
					x,
					y,
					16,
					4
			);
			graphics.blitSprite(
					RenderPipelines.CROSSHAIR,
					ATTACK_INDICATOR_PROGRESS,
					16,
					4,
					0,
					0,
					x,
					y,
					progressWidth,
					4
			);
		}
	}
}
