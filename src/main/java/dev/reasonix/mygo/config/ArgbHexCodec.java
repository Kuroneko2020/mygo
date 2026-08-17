package dev.reasonix.mygo.config;

import java.util.Locale;
import java.util.regex.Pattern;

public final class ArgbHexCodec {
	private static final Pattern EXACT = Pattern.compile("#[0-9A-Fa-f]{8}");
	private static final String ERROR = "ARGB color must match #AARRGGBB";

	private ArgbHexCodec() {
	}

	public static String format(int argb) {
		return String.format(Locale.ROOT, "#%08X", Integer.toUnsignedLong(argb));
	}

	public static int parse(String text) {
		if (text == null || !EXACT.matcher(text).matches()) {
			throw new IllegalArgumentException(ERROR);
		}
		return (int) Long.parseUnsignedLong(text.substring(1), 16);
	}
}
