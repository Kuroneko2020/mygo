package dev.reasonix.mygo.protocol;

/** Pure owner-aware mapping used by the client runtime lifecycle. */
public final class RuntimeModeResolver {
	private RuntimeModeResolver() {
	}

	public static RuntimeMode resolve(
			boolean acceptedHandshake,
			boolean serverGameplayEnabled,
			boolean clientAppearanceEnabled
	) {
		if (acceptedHandshake && serverGameplayEnabled) {
			return RuntimeMode.FULL;
		}
		return clientAppearanceEnabled
				? RuntimeMode.VISUAL_ONLY
				: RuntimeMode.DISABLED;
	}
}
