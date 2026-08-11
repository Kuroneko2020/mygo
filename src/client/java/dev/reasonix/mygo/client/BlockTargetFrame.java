package dev.reasonix.mygo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.reasonix.mygo.MyGoTags;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.target.BlockTargetProfile;
import dev.reasonix.mygo.target.BlockTargetRegionMath;
import dev.reasonix.mygo.target.BlockTargetSurface;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class BlockTargetFrame {
	private static final RenderStateDataKey<FrameData> FRAME_DATA =
			RenderStateDataKey.create(() -> "mygo:block_target_frame");
	private static final double FULL_SIZE_EPSILON = 1.0e-6;

	private BlockTargetFrame() {
	}

	static void register(
			ClientAccuracyController accuracy,
			ClientRuntimeState runtime
	) {
		LevelExtractionEvents.AFTER_BLOCK_OUTLINE_EXTRACTION.register(
				(context, hitResult) -> extract(
						context.levelState().blockOutlineRenderState,
						hitResult,
						accuracy,
						runtime
				)
		);
		LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register(
				(context, outlineState) -> {
					render(context, outlineState);
					return true;
				}
		);
	}

	private static void extract(
			BlockOutlineRenderState outlineState,
			HitResult hitResult,
			ClientAccuracyController accuracy,
			ClientRuntimeState runtime
	) {
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		ClientRuntimeState.View runtimeView = runtime.view();
		ClientRuntimeState.Snapshot runtimeSnapshot = runtimeView.snapshot();
		ClientCrosshairSettings crosshairSettings = ClientCrosshairSettings.from(
				runtimeView.appearance()
		);
		ClientBlockTargetSettings targetSettings = ClientBlockTargetSettings.from(
				runtimeView.appearance()
		);

		if (outlineState == null
				|| !shouldExtract(
						client,
						player,
						crosshairSettings,
						targetSettings,
						runtimeSnapshot
				)
				|| !(hitResult instanceof BlockHitResult blockHit)
				|| blockHit.getType() != HitResult.Type.BLOCK
				|| blockHit.isInside()
				|| blockHit.isWorldBorderHit()
				|| !outlineState.pos().equals(blockHit.getBlockPos())) {
			return;
		}
		BlockTargetProfile targetProfile = runtimeSnapshot
				.gameplayConfig()
				.blockTarget();

		double inaccuracyScale = BlockTargetRegionMath.inaccuracyScale(
				accuracy.computation().totalSlope(),
				accuracy.profile().maxMovementSlope()
		);
		double sideLengthRatio = targetProfile.sideLengthRatio(inaccuracyScale);

		if (!targetSettings.showFullSizeFrame()
				&& sideLengthRatio >= 1.0 - FULL_SIZE_EPSILON) {
			return;
		}

		BlockTargetSurface.resolve(
				outlineState.shape(),
				blockHit,
				sideLengthRatio
		).ifPresent(patch -> outlineState.setData(
				FRAME_DATA,
				FrameData.fromPatch(
						patch,
						targetSettings.frameColor(),
						targetSettings.frameWidthMultiplier()
				)
		));
	}

	private static boolean shouldExtract(
			Minecraft client,
			LocalPlayer player,
			ClientCrosshairSettings crosshairSettings,
			ClientBlockTargetSettings targetSettings,
			ClientRuntimeState.Snapshot runtime
	) {
		return player != null
				&& client.gameMode != null
				&& runtime.fullCapability(ActionCapability.TARGET_REGION_PREVIEW)
				&& crosshairSettings.masterEnabled()
				&& targetSettings.framePreviewEnabled()
				&& client.options.getCameraType().isFirstPerson()
				&& !player.isSpectator()
				&& !client.debugEntries.isCurrentlyEnabled(
						DebugScreenEntries.THREE_DIMENSIONAL_CROSSHAIR
				)
				&& !isActivelyUsingRangedAimItem(player);
	}

	private static boolean isActivelyUsingRangedAimItem(LocalPlayer player) {
		if (!player.isUsingItem()) {
			return false;
		}
		ItemStack useItem = player.getUseItem();
		return useItem.is(holder -> holder.is(MyGoTags.RANGED_AIM_ITEMS));
	}

	private static void render(
			LevelRenderContext context,
			BlockOutlineRenderState outlineState
	) {
		FrameData frame = outlineState.getData(FRAME_DATA);
		if (frame == null) {
			return;
		}

		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack poses = context.poseStack();
		poses.pushPose();
		poses.translate(
				frame.position().getX() - camera.x,
				frame.position().getY() - camera.y,
				frame.position().getZ() - camera.z
		);
		float width = context.gameRenderer()
				.gameRenderState()
				.windowRenderState
				.appropriateLineWidth * frame.widthMultiplier();
		context.submitNodeCollector().submitCustomGeometry(
				poses,
				RenderTypes.lines(),
				(pose, vertices) -> frame.emit(pose, vertices, width)
		);
		poses.popPose();
	}

	private static void emitLine(
			PoseStack.Pose pose,
			VertexConsumer vertices,
			BlockTargetSurface.Point3 start,
			BlockTargetSurface.Point3 end,
			int color,
			float width
	) {
		float dx = (float) (end.x() - start.x());
		float dy = (float) (end.y() - start.y());
		float dz = (float) (end.z() - start.z());
		float inverseLength = 1.0F / (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		dx *= inverseLength;
		dy *= inverseLength;
		dz *= inverseLength;

		vertices.addVertex(pose, (float) start.x(), (float) start.y(), (float) start.z())
				.setColor(color)
				.setNormal(pose, dx, dy, dz)
				.setLineWidth(width);
		vertices.addVertex(pose, (float) end.x(), (float) end.y(), (float) end.z())
				.setColor(color)
				.setNormal(pose, dx, dy, dz)
				.setLineWidth(width);
	}

	private record FrameData(
			BlockPos position,
			BlockTargetSurface.Point3 first,
			BlockTargetSurface.Point3 second,
			BlockTargetSurface.Point3 third,
			BlockTargetSurface.Point3 fourth,
			int color,
			float widthMultiplier
	) {
		static FrameData fromPatch(
				BlockTargetSurface.FacePatch patch,
				int color,
				float widthMultiplier
		) {
			BlockTargetSurface.Point3[] corners = patch.corners();
			return new FrameData(
					patch.position(),
					corners[0],
					corners[1],
					corners[2],
					corners[3],
					color,
					widthMultiplier
			);
		}

		void emit(PoseStack.Pose pose, VertexConsumer vertices, float width) {
			emitLine(pose, vertices, first, second, color, width);
			emitLine(pose, vertices, second, third, color, width);
			emitLine(pose, vertices, third, fourth, color, width);
			emitLine(pose, vertices, fourth, first, color, width);
		}
	}
}
