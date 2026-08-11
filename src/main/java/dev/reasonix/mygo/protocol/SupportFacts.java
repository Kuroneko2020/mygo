package dev.reasonix.mygo.protocol;

/** Side-neutral physical facts used to classify player or root-vehicle support. */
public record SupportFacts(
		boolean mounted,
		boolean solidGround,
		boolean climbable,
		boolean fluid,
		boolean rail,
		boolean taggedVehicleSupport,
		boolean fallFlying
) {
}
