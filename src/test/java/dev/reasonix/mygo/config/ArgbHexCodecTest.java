package dev.reasonix.mygo.config;

import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ArgbHexCodecTest {
	@Test
	void formatsEveryBoundaryAsNineUppercaseCharacters() {
		assertEquals("#00000000", ArgbHexCodec.format(0x00000000));
		assertEquals("#7FFFFFFF", ArgbHexCodec.format(0x7FFFFFFF));
		assertEquals("#80000000", ArgbHexCodec.format(0x80000000));
		assertEquals("#FFFFFFFF", ArgbHexCodec.format(0xFFFFFFFF));
		assertEquals("#0012AB0F", ArgbHexCodec.format(0x0012AB0F));
	}

	@Test
	void parsesLowercaseAndPreservesAllThirtyTwoBits() {
		assertEquals(0x0012AB0F, ArgbHexCodec.parse("#0012ab0f"));
		assertEquals(Integer.MIN_VALUE, ArgbHexCodec.parse("#80000000"));
		assertEquals(-1, ArgbHexCodec.parse("#FFFFFFFF"));
	}

	@ParameterizedTest
	@MethodSource("invalidInputs")
	void rejectsEveryInvalidInputWithTheExactMessage(String input) {
		IllegalArgumentException exception = assertThrows(
				IllegalArgumentException.class,
				() -> ArgbHexCodec.parse(input)
		);
		assertEquals("ARGB color must match #AARRGGBB", exception.getMessage());
	}

	private static Stream<Arguments> invalidInputs() {
		return Stream.of(
				Arguments.of((String) null),
				Arguments.of(""),
				Arguments.of("#"),
				Arguments.of("#112233"),
				Arguments.of("#0112233"),
				Arguments.of("#001122334"),
				Arguments.of("00112233"),
				Arguments.of("0x00112233"),
				Arguments.of(" #00112233"),
				Arguments.of("#00112233 "),
				Arguments.of("#00112G33"),
				Arguments.of("#00112233extra")
		);
	}
}
