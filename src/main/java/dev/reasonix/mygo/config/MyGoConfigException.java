package dev.reasonix.mygo.config;

/**
 * Reports a malformed, unsupported, or semantically invalid configuration.
 */
public final class MyGoConfigException extends Exception {
	public MyGoConfigException(String message) {
		super(message);
	}

	public MyGoConfigException(String message, Throwable cause) {
		super(message, cause);
	}
}
