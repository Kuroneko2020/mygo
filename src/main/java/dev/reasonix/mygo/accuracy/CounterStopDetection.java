package dev.reasonix.mygo.accuracy;

/** One shared client/server counter-stop input classification. */
public record CounterStopDetection(
		boolean active,
		boolean movementInputPresent,
		double inputDot
) {
}
