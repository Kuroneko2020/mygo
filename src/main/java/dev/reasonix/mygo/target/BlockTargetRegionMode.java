package dev.reasonix.mygo.target;

/**
 * Controls how much of the visible block face accepts an action.
 */
public enum BlockTargetRegionMode {
	/** Uses the complete vanilla target region. */
	OFF,

	/** Shrinks from the complete region as total inaccuracy increases. */
	DYNAMIC,

	/** Always uses the configured side-length ratio. */
	FIXED
}
