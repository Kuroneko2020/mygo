package dev.reasonix.mygo.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.reasonix.mygo.accuracy.AccuracyProfile;
import dev.reasonix.mygo.target.BlockTargetProfile;
import dev.reasonix.mygo.target.BlockTargetRegionMode;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Strict JSON codecs for both independently owned configuration documents.
 * Unknown fields are deliberately ignored to allow forward-compatible notes,
 * while known fields must have the exact expected JSON type.
 */
public final class MyGoConfigJson {
	private static final Gson GSON = new GsonBuilder()
			.setPrettyPrinting()
			.disableHtmlEscaping()
			.create();

	private MyGoConfigJson() {
	}

	public static String encodeGameplay(GameplayConfig config) {
		Objects.requireNonNull(config, "config");
		JsonObject root = new JsonObject();
		root.addProperty("formatVersion", config.formatVersion());
		root.addProperty("gameplayEnabled", config.gameplayEnabled());
		root.addProperty(
				"leftClickRandomizationEnabled",
				config.leftClickRandomizationEnabled()
		);
		root.addProperty(
				"rightClickRandomizationEnabled",
				config.rightClickRandomizationEnabled()
		);
		root.add("accuracy", encodeAccuracy(config.accuracy()));
		root.add("blockTarget", encodeBlockTarget(config.blockTarget()));
		return GSON.toJson(root) + System.lineSeparator();
	}

	public static DecodedConfig<GameplayConfig> decodeGameplay(String json)
			throws MyGoConfigException {
		MigratedJson migrated = parseAndMigrate(json, "gameplay", DocumentKind.GAMEPLAY);
		JsonObject root = migrated.root();
		try {
			GameplayConfig config = new GameplayConfig(
					readInt(root, "formatVersion"),
					readBoolean(root, "gameplayEnabled"),
					readBoolean(root, "leftClickRandomizationEnabled"),
					readBoolean(root, "rightClickRandomizationEnabled"),
					decodeAccuracy(readObject(root, "accuracy")),
					decodeBlockTarget(readObject(root, "blockTarget"))
			);
			return new DecodedConfig<>(
					config,
					migrated.sourceFormatVersion(),
					migrated.migrated()
			);
		} catch (IllegalArgumentException | NullPointerException exception) {
			throw invalid("gameplay", exception);
		}
	}

	public static String encodeClientAppearance(ClientAppearanceConfig config) {
		Objects.requireNonNull(config, "config");
		JsonObject root = new JsonObject();
		root.addProperty("formatVersion", config.formatVersion());
		root.addProperty("appearanceEnabled", config.appearanceEnabled());
		root.addProperty("csCrosshairEnabled", config.csCrosshairEnabled());
		root.add("csCrosshair", encodeCsCrosshair(config.csCrosshair()));
		root.addProperty(
				"vanillaCrosshairDynamicSpreadEnabled",
				config.vanillaCrosshairDynamicSpreadEnabled()
		);
		root.addProperty("centerDotEnabled", config.centerDotEnabled());
		root.addProperty("blockTargetFrameEnabled", config.blockTargetFrameEnabled());
		root.addProperty("showFullSizeFrame", config.showFullSizeFrame());
		root.addProperty("frameColor", config.frameColor());
		root.addProperty("frameWidthMultiplier", config.frameWidthMultiplier());
		root.addProperty("actionMarkerEnabled", config.actionMarkerEnabled());
		root.addProperty(
				"actionMarkerDurationSeconds",
				config.actionMarkerDurationSeconds()
		);
		root.addProperty("acceptedMarkerColor", config.acceptedMarkerColor());
		root.addProperty("rejectedMarkerColor", config.rejectedMarkerColor());
		root.addProperty("counterStopSoundEnabled", config.counterStopSoundEnabled());
		root.addProperty("counterStopSoundVolume", config.counterStopSoundVolume());
		return GSON.toJson(root) + System.lineSeparator();
	}

	public static DecodedConfig<ClientAppearanceConfig> decodeClientAppearance(String json)
			throws MyGoConfigException {
		MigratedJson migrated = parseAndMigrate(
				json,
				"client appearance",
				DocumentKind.CLIENT_APPEARANCE
		);
		JsonObject root = migrated.root();
		try {
			ClientAppearanceConfig config = new ClientAppearanceConfig(
					readInt(root, "formatVersion"),
					readBoolean(root, "appearanceEnabled"),
					readBoolean(root, "csCrosshairEnabled"),
					decodeCsCrosshair(readObject(root, "csCrosshair")),
					readBoolean(root, "vanillaCrosshairDynamicSpreadEnabled"),
					readBoolean(root, "centerDotEnabled"),
					readBoolean(root, "blockTargetFrameEnabled"),
					readBoolean(root, "showFullSizeFrame"),
					readInt(root, "frameColor"),
					(float) readDouble(root, "frameWidthMultiplier"),
					readBoolean(root, "actionMarkerEnabled"),
					readDouble(root, "actionMarkerDurationSeconds"),
					readInt(root, "acceptedMarkerColor"),
					readInt(root, "rejectedMarkerColor"),
					readBoolean(root, "counterStopSoundEnabled"),
					readDouble(root, "counterStopSoundVolume")
			);
			return new DecodedConfig<>(
					config,
					migrated.sourceFormatVersion(),
					migrated.migrated()
			);
		} catch (IllegalArgumentException | NullPointerException exception) {
			throw invalid("client appearance", exception);
		}
	}

	private static JsonObject encodeAccuracy(AccuracyProfile profile) {
		JsonObject json = new JsonObject();
		json.addProperty("referenceSpeed", profile.referenceSpeed());
		json.addProperty("jumpVerticalReference", profile.jumpVerticalReference());
		json.addProperty("preciseRatio", profile.preciseRatio());
		json.addProperty("counterStopResetRatio", profile.counterStopResetRatio());
		json.addProperty("groundCapRatio", profile.groundCapRatio());
		json.addProperty("movementExponent", profile.movementExponent());
		json.addProperty("maxMovementSlope", profile.maxMovementSlope());
		json.addProperty("airBaseSlope", profile.airBaseSlope());
		json.addProperty("verticalAirBaseSlope", profile.verticalAirBaseSlope());
		json.addProperty("verticalAirScaleCap", profile.verticalAirScaleCap());
		json.addProperty("totalSlopeCap", profile.totalSlopeCap());
		json.addProperty("landingRecoverySeconds", profile.landingRecoverySeconds());
		json.addProperty(
				"naturalMovementRecoverySeconds",
				profile.naturalMovementRecoverySeconds()
		);
		json.addProperty(
				"counterStopRecoverySeconds",
				profile.counterStopRecoverySeconds()
		);
		json.addProperty("sneakingMaxMovementScale", profile.sneakingMaxMovementScale());
		json.addProperty(
				"sneakingReferenceSpeedRatio",
				profile.sneakingReferenceSpeedRatio()
		);
		return json;
	}

	private static JsonObject encodeCsCrosshair(CsCrosshairConfig config) {
		JsonObject json = new JsonObject();
		json.addProperty("style", config.style().name());
		json.addProperty("length", config.length());
		json.addProperty("thickness", config.thickness());
		json.addProperty("gap", config.gap());
		json.addProperty("tStyle", config.tStyle());
		json.addProperty("centerDot", config.centerDot());
		json.addProperty("centerDotSize", config.centerDotSize());
		json.addProperty("colorArgb", config.colorArgb());
		json.addProperty("outline", config.outline());
		json.addProperty("outlineColorArgb", config.outlineColorArgb());
		json.addProperty("outlineThickness", config.outlineThickness());
		return json;
	}

	private static CsCrosshairConfig decodeCsCrosshair(JsonObject json)
			throws MyGoConfigException {
		String styleName = readString(json, "style");
		CsCrosshairStyle style;
		try {
			style = CsCrosshairStyle.valueOf(styleName);
		} catch (IllegalArgumentException exception) {
			throw new MyGoConfigException("csCrosshair.style is unknown: " + styleName, exception);
		}
		return new CsCrosshairConfig(
				style,
				readDouble(json, "length"),
				readDouble(json, "thickness"),
				readDouble(json, "gap"),
				readBoolean(json, "tStyle"),
				readBoolean(json, "centerDot"),
				readDouble(json, "centerDotSize"),
				readInt(json, "colorArgb"),
				readBoolean(json, "outline"),
				readInt(json, "outlineColorArgb"),
				readDouble(json, "outlineThickness")
		);
	}

	private static AccuracyProfile decodeAccuracy(JsonObject json)
			throws MyGoConfigException {
		return new AccuracyProfile(
				readDouble(json, "referenceSpeed"),
				readDouble(json, "jumpVerticalReference"),
				readDouble(json, "preciseRatio"),
				readDouble(json, "counterStopResetRatio"),
				readDouble(json, "groundCapRatio"),
				readDouble(json, "movementExponent"),
				readDouble(json, "maxMovementSlope"),
				readDouble(json, "airBaseSlope"),
				readDouble(json, "verticalAirBaseSlope"),
				readDouble(json, "verticalAirScaleCap"),
				readDouble(json, "totalSlopeCap"),
				readDouble(json, "landingRecoverySeconds"),
				readDouble(json, "naturalMovementRecoverySeconds"),
				readDouble(json, "counterStopRecoverySeconds"),
				readDouble(json, "sneakingMaxMovementScale"),
				readDouble(json, "sneakingReferenceSpeedRatio")
		);
	}

	private static JsonObject encodeBlockTarget(BlockTargetProfile profile) {
		JsonObject json = new JsonObject();
		json.addProperty("mode", profile.mode().name());
		json.addProperty(
				"dynamicMinimumSideLengthRatio",
				profile.dynamicMinimumSideLengthRatio()
		);
		json.addProperty("fixedSideLengthRatio", profile.fixedSideLengthRatio());
		return json;
	}

	private static BlockTargetProfile decodeBlockTarget(JsonObject json)
			throws MyGoConfigException {
		String modeName = readString(json, "mode");
		BlockTargetRegionMode mode;
		try {
			mode = BlockTargetRegionMode.valueOf(modeName);
		} catch (IllegalArgumentException exception) {
			throw new MyGoConfigException("blockTarget.mode is unknown: " + modeName, exception);
		}
		return new BlockTargetProfile(
				mode,
				readDouble(json, "dynamicMinimumSideLengthRatio"),
				readDouble(json, "fixedSideLengthRatio")
		);
	}

	private static MigratedJson parseAndMigrate(
			String json,
			String documentName,
			DocumentKind documentKind
	)
			throws MyGoConfigException {
		Objects.requireNonNull(json, "json");
		JsonElement element;
		try {
			element = JsonParser.parseString(json);
		} catch (JsonParseException | IllegalStateException exception) {
			throw new MyGoConfigException(documentName + " configuration is not valid JSON", exception);
		}
		if (!element.isJsonObject()) {
			throw new MyGoConfigException(documentName + " configuration root must be an object");
		}

		JsonObject root = element.getAsJsonObject();
		int sourceVersion = root.has("formatVersion")
				? readInt(root, "formatVersion")
				: ConfigFormat.LEGACY_UNVERSIONED;
		if (sourceVersion < ConfigFormat.LEGACY_UNVERSIONED) {
			throw new MyGoConfigException("formatVersion must not be negative");
		}
		if (sourceVersion > ConfigFormat.CURRENT_VERSION) {
			throw new MyGoConfigException(
					"formatVersion " + sourceVersion + " is newer than supported version "
							+ ConfigFormat.CURRENT_VERSION
			);
		}

		JsonObject migratedRoot = root.deepCopy();
		int workingVersion = sourceVersion;
		while (workingVersion < ConfigFormat.CURRENT_VERSION) {
			workingVersion = migrateOneVersion(
					migratedRoot,
					workingVersion,
					documentKind
			);
		}
		return new MigratedJson(
				migratedRoot,
				sourceVersion,
				sourceVersion != ConfigFormat.CURRENT_VERSION
		);
	}

	/**
	 * Migration chain entry point. Version zero predates the explicit
	 * formatVersion member; its older client document also predates the frozen
	 * frame, marker, and sound-presentation fields, which are added only when
	 * absent.
	 */
	private static int migrateOneVersion(
			JsonObject root,
			int sourceVersion,
			DocumentKind documentKind
	)
			throws MyGoConfigException {
		if (sourceVersion == ConfigFormat.LEGACY_UNVERSIONED) {
			if (documentKind == DocumentKind.CLIENT_APPEARANCE) {
				addMissingClientAppearanceFields(root);
			}
			root.addProperty("formatVersion", 1);
			return 1;
		}
		if (sourceVersion == 1) {
			if (documentKind == DocumentKind.CLIENT_APPEARANCE
					&& !root.has("csCrosshair")) {
				JsonObject versionTwoCrosshair = encodeCsCrosshair(CsCrosshairConfig.defaults());
				versionTwoCrosshair.remove("outlineColorArgb");
				root.add("csCrosshair", versionTwoCrosshair);
			}
			root.addProperty("formatVersion", 2);
			return 2;
		}
		if (sourceVersion == 2) {
			if (documentKind == DocumentKind.CLIENT_APPEARANCE) {
				JsonObject crosshair = readObject(root, "csCrosshair");
				addIfAbsent(
						crosshair,
						"outlineColorArgb",
						CsCrosshairConfig.defaults().outlineColorArgb()
				);
			}
			root.addProperty("formatVersion", 3);
			return 3;
		}
		throw new MyGoConfigException("No migration exists from formatVersion " + sourceVersion);
	}

	private static void addMissingClientAppearanceFields(JsonObject root) {
		ClientAppearanceConfig defaults = ClientAppearanceConfig.defaults();
		addIfAbsent(root, "appearanceEnabled", defaults.appearanceEnabled());
		addIfAbsent(root, "showFullSizeFrame", defaults.showFullSizeFrame());
		addIfAbsent(root, "frameColor", defaults.frameColor());
		addIfAbsent(root, "frameWidthMultiplier", defaults.frameWidthMultiplier());
		addIfAbsent(
				root,
				"actionMarkerDurationSeconds",
				defaults.actionMarkerDurationSeconds()
		);
		addIfAbsent(root, "acceptedMarkerColor", defaults.acceptedMarkerColor());
		addIfAbsent(root, "rejectedMarkerColor", defaults.rejectedMarkerColor());
		addIfAbsent(root, "counterStopSoundVolume", defaults.counterStopSoundVolume());
	}

	private static void addIfAbsent(JsonObject root, String name, boolean value) {
		if (!root.has(name)) {
			root.addProperty(name, value);
		}
	}

	private static void addIfAbsent(JsonObject root, String name, Number value) {
		if (!root.has(name)) {
			root.addProperty(name, value);
		}
	}

	private static JsonObject readObject(JsonObject object, String name)
			throws MyGoConfigException {
		JsonElement value = required(object, name);
		if (!value.isJsonObject()) {
			throw wrongType(name, "object");
		}
		return value.getAsJsonObject();
	}

	private static boolean readBoolean(JsonObject object, String name)
			throws MyGoConfigException {
		JsonPrimitive value = primitive(object, name);
		if (!value.isBoolean()) {
			throw wrongType(name, "boolean");
		}
		return value.getAsBoolean();
	}

	private static String readString(JsonObject object, String name)
			throws MyGoConfigException {
		JsonPrimitive value = primitive(object, name);
		if (!value.isString()) {
			throw wrongType(name, "string");
		}
		return value.getAsString();
	}

	private static int readInt(JsonObject object, String name)
			throws MyGoConfigException {
		JsonPrimitive value = primitive(object, name);
		if (!value.isNumber()) {
			throw wrongType(name, "integer");
		}
		try {
			BigDecimal decimal = value.getAsBigDecimal();
			return decimal.intValueExact();
		} catch (ArithmeticException | NumberFormatException exception) {
			throw new MyGoConfigException(name + " must be an exact 32-bit integer", exception);
		}
	}

	private static double readDouble(JsonObject object, String name)
			throws MyGoConfigException {
		JsonPrimitive value = primitive(object, name);
		if (!value.isNumber()) {
			throw wrongType(name, "number");
		}
		try {
			return value.getAsDouble();
		} catch (NumberFormatException exception) {
			throw new MyGoConfigException(name + " is not a valid number", exception);
		}
	}

	private static JsonPrimitive primitive(JsonObject object, String name)
			throws MyGoConfigException {
		JsonElement value = required(object, name);
		if (!value.isJsonPrimitive()) {
			throw new MyGoConfigException(name + " must be a JSON primitive");
		}
		return value.getAsJsonPrimitive();
	}

	private static JsonElement required(JsonObject object, String name)
			throws MyGoConfigException {
		JsonElement value = object.get(name);
		if (value == null || value.isJsonNull()) {
			throw new MyGoConfigException("Required field is missing or null: " + name);
		}
		return value;
	}

	private static MyGoConfigException wrongType(String name, String expected) {
		return new MyGoConfigException(name + " must be a JSON " + expected);
	}

	private static MyGoConfigException invalid(String documentName, RuntimeException cause) {
		return new MyGoConfigException(
				documentName + " configuration is invalid: " + cause.getMessage(),
				cause
		);
	}

	private record MigratedJson(
			JsonObject root,
			int sourceFormatVersion,
			boolean migrated
	) {
	}

	private enum DocumentKind {
		GAMEPLAY,
		CLIENT_APPEARANCE
	}
}
