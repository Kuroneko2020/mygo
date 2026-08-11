package dev.reasonix.mygo.client;

import dev.reasonix.mygo.client.feedback.ActionFeedbackVisibility;
import dev.reasonix.mygo.client.feedback.ClientActionFeedbackState;
import dev.reasonix.mygo.client.feedback.MarkerKind;
import dev.reasonix.mygo.client.feedback.SignedAimProjection;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.protocol.ActionCapability;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;

import java.util.List;

/** Short HUD-space feedback for authoritative hidden-aim action settlements. */
public final class ActionFeedbackHud {
	private static final Identifier ELEMENT_ID =
			Identifier.fromNamespaceAndPath("mygo", "action_feedback");
	private static final int POINT_RADIUS = 1;
	private static final int CROSS_RADIUS = 2;

	private ActionFeedbackHud() {
	}

	/** Registration is deliberately separate from the client initializer. */
	public static void register(
			ClientActionFeedbackState feedback,
			ClientRuntimeState runtime
	) {
		HudElementRegistry.addLast(
				ELEMENT_ID,
				(graphics, deltaTracker) -> extract(graphics, feedback, runtime)
		);
	}

	private static void extract(
			GuiGraphicsExtractor graphics,
			ClientActionFeedbackState feedback,
			ClientRuntimeState runtime
	) {
		List<ClientActionFeedbackState.Marker> markers = feedback.snapshot(System.nanoTime());
		if (markers.isEmpty()) {
			return;
		}

		Minecraft client = Minecraft.getInstance();
		ClientRuntimeState.View view = runtime.view();
		ClientRuntimeState.Snapshot snapshot = view.snapshot();
		ClientAppearanceConfig appearance = view.appearance();
		boolean playerAvailable = client.player != null;
		if (!ActionFeedbackVisibility.shouldRender(new ActionFeedbackVisibility.Conditions(
				snapshot.fullCapability(ActionCapability.ACTION_MARKER),
				snapshot.authorityReady(),
				appearance.appearanceEnabled(),
				appearance.actionMarkerEnabled(),
				playerAvailable,
				client.gameMode != null,
				client.options.getCameraType().isFirstPerson(),
				playerAvailable && client.player.isSpectator(),
				client.gameRenderer.gameRenderState().guiRenderState.isHudHidden,
				client.getDebugOverlay().showDebugScreen()
						|| client.debugEntries.isCurrentlyEnabled(
								DebugScreenEntries.THREE_DIMENSIONAL_CROSSHAIR
						)
		))) {
			return;
		}

		Matrix4f projection = client.gameRenderer
				.gameRenderState()
				.levelRenderState
				.cameraRenderState
				.projectionMatrix;
		if (!hasUsableProjection(projection)) {
			return;
		}

		double horizontalProjectionScale = Math.abs(projection.m00());
		double verticalProjectionScale = Math.abs(projection.m11());
		graphics.nextStratum();
		for (ClientActionFeedbackState.Marker marker : markers) {
			SignedAimProjection.GuiPoint point = SignedAimProjection.project(
					marker.offsetX(),
					marker.offsetY(),
					horizontalProjectionScale,
					verticalProjectionScale,
					graphics.guiWidth(),
					graphics.guiHeight()
			);
			if (!insideDrawableArea(point, graphics.guiWidth(), graphics.guiHeight())) {
				continue;
			}
			int x = (int) Math.round(point.x());
			int y = (int) Math.round(point.y());
			if (marker.kind() == MarkerKind.ACCEPTED) {
				drawAccepted(graphics, x, y, appearance.acceptedMarkerColor());
			} else {
				drawRejected(graphics, x, y, appearance.rejectedMarkerColor());
			}
		}
	}

	private static boolean hasUsableProjection(Matrix4f projection) {
		return projection != null
				&& Float.isFinite(projection.m00())
				&& Float.isFinite(projection.m11())
				&& projection.m00() != 0.0F
				&& projection.m11() != 0.0F;
	}

	private static boolean insideDrawableArea(
			SignedAimProjection.GuiPoint point,
			int guiWidth,
			int guiHeight
	) {
		return point.x() >= -CROSS_RADIUS
				&& point.x() <= guiWidth + CROSS_RADIUS
				&& point.y() >= -CROSS_RADIUS
				&& point.y() <= guiHeight + CROSS_RADIUS;
	}

	private static void drawAccepted(
			GuiGraphicsExtractor graphics,
			int x,
			int y,
			int color
	) {
		graphics.fill(
				x - POINT_RADIUS,
				y - POINT_RADIUS,
				x + POINT_RADIUS + 1,
				y + POINT_RADIUS + 1,
				color
		);
	}

	private static void drawRejected(
			GuiGraphicsExtractor graphics,
			int x,
			int y,
			int color
	) {
		for (int offset = -CROSS_RADIUS; offset <= CROSS_RADIUS; offset++) {
			graphics.fill(x + offset, y + offset, x + offset + 1, y + offset + 1, color);
			graphics.fill(x + offset, y - offset, x + offset + 1, y - offset + 1, color);
		}
	}
}
