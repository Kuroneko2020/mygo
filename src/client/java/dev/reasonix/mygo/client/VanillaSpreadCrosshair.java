package dev.reasonix.mygo.client;

import dev.reasonix.mygo.accuracy.CrosshairGapMath;
import dev.reasonix.mygo.client.feedback.ClientCrosshairPulseState;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.crosshair.CsCrosshairLayout;
import dev.reasonix.mygo.crosshair.CsCrosshairRect;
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
			ClientRuntimeState runtime,
			ClientCrosshairPulseState pulse
	) {
		HudElementRegistry.replaceElement(
				VanillaHudElements.CROSSHAIR,
				original -> (graphics, deltaTracker) -> {
					Minecraft client = Minecraft.getInstance();
					ClientAppearanceConfig appearance = runtime.view().appearance();
					boolean playerAvailable = client.player != null;
					boolean gameModeAvailable = client.gameMode != null;
					boolean firstPerson = client.options.getCameraType().isFirstPerson();
					boolean spectator = gameModeAvailable
							&& client.gameMode.getPlayerMode() == GameType.SPECTATOR;
					boolean debugCrosshair = client.debugEntries.isCurrentlyEnabled(
							DebugScreenEntries.THREE_DIMENSIONAL_CROSSHAIR
					);
					boolean mayNeedProjection = appearance.appearanceEnabled()
							&& playerAvailable
							&& gameModeAvailable
							&& firstPerson
							&& !spectator
							&& !debugCrosshair
							&& (appearance.csCrosshairEnabled()
									|| appearance.vanillaCrosshairDynamicSpreadEnabled());
					Matrix4f projection = mayNeedProjection ? projection(client) : null;
					CrosshairRenderMode mode = CrosshairRenderMode.decide(
							new CrosshairRenderMode.Conditions(
									appearance.appearanceEnabled(),
									appearance.csCrosshairEnabled(),
									appearance.vanillaCrosshairDynamicSpreadEnabled(),
									playerAvailable,
									gameModeAvailable,
									firstPerson,
									spectator,
									debugCrosshair,
									hasUsableProjection(projection)
							)
					);

					switch (mode) {
						case VANILLA_ORIGINAL -> original.extractRenderState(graphics, deltaTracker);
						case VANILLA_SPREAD -> {
							CrosshairGapMath.ProjectedGap gap = appearance
									.vanillaCrosshairDynamicSpreadEnabled()
									? projectGap(accuracy, projection, graphics)
									: new CrosshairGapMath.ProjectedGap(0, 0);
							drawCrosshair(graphics, gap, appearance.centerDotEnabled());
							drawAttackIndicator(graphics, client);
						}
						case CS_CUSTOM -> {
							CrosshairGapMath.ProjectedGap gap = projectGap(
									accuracy,
									projection,
									graphics
							);
							drawCsCrosshair(
									graphics,
									appearance,
									gap,
									pulse.pulsePixels(System.nanoTime())
							);
							drawAttackIndicator(graphics, client);
						}
					}
				}
		);
	}

	private static Matrix4f projection(Minecraft client) {
		return client.gameRenderer
				.gameRenderState()
				.levelRenderState
				.cameraRenderState
				.projectionMatrix;
	}

	private static boolean hasUsableProjection(Matrix4f projection) {
		return projection != null
				&& Float.isFinite(projection.m00())
				&& Float.isFinite(projection.m11())
				&& projection.m00() != 0.0F
				&& projection.m11() != 0.0F;
	}

	private static CrosshairGapMath.ProjectedGap projectGap(
			ClientAccuracyController accuracy,
			Matrix4f projection,
			GuiGraphicsExtractor graphics
	) {
		return CrosshairGapMath.project(
				accuracy.computation().totalSlope(),
				Math.abs(projection.m00()),
				Math.abs(projection.m11()),
				graphics.guiWidth(),
				graphics.guiHeight()
		);
	}

	private static void drawCsCrosshair(
			GuiGraphicsExtractor graphics,
			ClientAppearanceConfig appearance,
			CrosshairGapMath.ProjectedGap gap,
			double legacyPulsePixels
	) {
		graphics.nextStratum();
		for (CsCrosshairRect rect : CsCrosshairLayout.compute(
				graphics.guiWidth(),
				graphics.guiHeight(),
				graphics.guiWidth() / 2,
				graphics.guiHeight() / 2,
				appearance.csCrosshair(),
				gap,
				legacyPulsePixels
		)) {
			graphics.fill(
					rect.x(),
					rect.y(),
					rect.x() + rect.width(),
					rect.y() + rect.height(),
					rect.argb()
			);
		}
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

enum CrosshairRenderMode {
	VANILLA_ORIGINAL(false),
	VANILLA_SPREAD(true),
	CS_CUSTOM(true);

	private final boolean drawAttackIndicatorAfterCrosshair;

	CrosshairRenderMode(boolean drawAttackIndicatorAfterCrosshair) {
		this.drawAttackIndicatorAfterCrosshair = drawAttackIndicatorAfterCrosshair;
	}

	boolean drawAttackIndicatorAfterCrosshair() {
		return drawAttackIndicatorAfterCrosshair;
	}

	static CrosshairRenderMode decide(Conditions conditions) {
		if (!conditions.appearanceEnabled()
				|| !conditions.playerAvailable()
				|| !conditions.gameModeAvailable()
				|| !conditions.firstPerson()
				|| conditions.spectator()
				|| conditions.threeDimensionalDebugCrosshair()) {
			return VANILLA_ORIGINAL;
		}
		if (conditions.csEnabled()) {
			return conditions.projectionUsable() ? CS_CUSTOM : VANILLA_ORIGINAL;
		}
		if (!conditions.dynamicSpreadEnabled()) {
			return VANILLA_SPREAD;
		}
		return conditions.projectionUsable() ? VANILLA_SPREAD : VANILLA_ORIGINAL;
	}

	record Conditions(
			boolean appearanceEnabled,
			boolean csEnabled,
			boolean dynamicSpreadEnabled,
			boolean playerAvailable,
			boolean gameModeAvailable,
			boolean firstPerson,
			boolean spectator,
			boolean threeDimensionalDebugCrosshair,
			boolean projectionUsable
	) {
	}
}
