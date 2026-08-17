package dev.reasonix.mygo.client;

import dev.reasonix.mygo.config.ArgbHexCodec;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/** Immutable text-editor state for one transactional ARGB color field. */
record ArgbEditorState(String rawText, int lastValidArgb, Optional<Error> error) {
	ArgbEditorState {
		Objects.requireNonNull(rawText, "rawText");
		Objects.requireNonNull(error, "error");
	}

	static ArgbEditorState fromArgb(int argb) {
		return new ArgbEditorState(ArgbHexCodec.format(argb), argb, Optional.empty());
	}

	EditResult edit(String replacement) {
		try {
			int parsed = ArgbHexCodec.parse(replacement);
			return new EditResult(
					new ArgbEditorState(replacement, parsed, Optional.empty()),
					OptionalInt.of(parsed)
			);
		} catch (IllegalArgumentException exception) {
			return new EditResult(
					new ArgbEditorState(
							Objects.requireNonNullElse(replacement, ""),
							lastValidArgb,
							Optional.of(Error.INVALID_FORMAT)
					),
					OptionalInt.empty()
			);
		}
	}

	boolean valid() {
		return error.isEmpty();
	}

	enum Error {
		INVALID_FORMAT
	}

	record EditResult(ArgbEditorState state, OptionalInt acceptedArgb) {
	}
}
