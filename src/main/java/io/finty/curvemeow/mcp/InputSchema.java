package io.finty.curvemeow.mcp;

import static io.finty.curvemeow.mcp.Json.*;

import com.google.gson.*;

import java.util.*;

/** The small set of JSON Schema constructs shared by tool and operation signatures. */
public final class InputSchema {
    private InputSchema() {}

    public static JsonObject text(String... values) {
        var rule = obj("type", "string", "minLength", 1, "maxLength", 128, "pattern", "\\S");
        if (values.length > 0) rule.add("enum", new Gson().toJsonTree(values));
        return rule;
    }

    public static JsonObject range(int min, int max) {
        return obj("type", "integer", "minimum", min, "maximum", max);
    }

    public static JsonObject array(int min, int max, JsonObject items) {
        return obj("type", "array", "minItems", min, "maxItems", max, "items", items);
    }

    public static JsonObject object(JsonObject props, List<String> required) {
        return obj(
                "type",
                "object",
                "properties",
                props,
                "required",
                required,
                "additionalProperties",
                false);
    }

    public static void validate(JsonObject schema, JsonObject args) {
        validate(schema, args, "arguments");
    }

    private static void validate(JsonObject rule, JsonElement value, String path) {
        try {
            validateRule(rule, value, path);
        } catch (ToolFailure e) {
            throw e;
        } catch (IllegalArgumentException e) {
            throw ToolFailure.invalid(path, error(e)).phase("validate");
        }
    }

    private static void validateRule(JsonObject rule, JsonElement value, String path) {
        // Alternatives differ by type or by array length.
        if (rule.has("oneOf")) {
            for (var option : rule.getAsJsonArray("oneOf")) {
                var variant = option.getAsJsonObject();
                if (variant.has("minItems")
                        ? value.isJsonArray()
                                && variant.get("minItems").getAsInt()
                                        == value.getAsJsonArray().size()
                        : !value.isJsonArray()) {
                    validate(variant, value, path);
                    return;
                }
            }
            throw new IllegalArgumentException("Invalid array length at " + path);
        }
        if (rule.has("anyOf")) {
            if (!value.isJsonNull())
                validate(rule.getAsJsonArray("anyOf").get(0).getAsJsonObject(), value, path);
            return;
        }
        if (rule.has("const") && !rule.get("const").equals(value))
            throw new ToolFailure(
                            "UNSUPPORTED_FEATURE",
                            path,
                            "Unsupported value at " + path,
                            "Allowed value: " + rule.get("const"))
                    .phase("validate");
        if (rule.has("enum") && !rule.getAsJsonArray("enum").contains(value)) {
            boolean format = path.endsWith(".format") || path.endsWith(".format_id");
            throw new ToolFailure(
                            format ? "UNSUPPORTED_FORMAT" : "INVALID_ARGUMENT",
                            path,
                            "Invalid choice at " + path,
                            "Allowed values: " + rule.get("enum"))
                    .phase("validate");
        }
        switch (rule.get("type").getAsString()) {
            case "boolean" ->
                    check(
                            value instanceof JsonPrimitive p && p.isBoolean(),
                            "Expected boolean at " + path);
            case "object" -> {
                check(value.isJsonObject(), "Expected object at " + path);
                var data = value.getAsJsonObject();
                var props = rule.getAsJsonObject("properties");
                for (var key : rule.getAsJsonArray("required"))
                    if (!data.has(key.getAsString()))
                        throw ToolFailure.invalid(
                                        path + "." + key.getAsString(),
                                        "Missing " + path + "." + key.getAsString())
                                .phase("validate");
                for (var key : data.keySet()) {
                    if (props.has(key))
                        validate(props.getAsJsonObject(key), data.get(key), path + "." + key);
                    else if (rule.has("additionalProperties")
                            && !rule.get("additionalProperties").getAsBoolean())
                        throw ToolFailure.invalid(
                                        path + "." + key, "Unknown argument " + path + "." + key)
                                .phase("validate");
                }
            }
            case "array" -> {
                check(value.isJsonArray(), "Expected array at " + path);
                var data = value.getAsJsonArray();
                check(
                        data.size() >= rule.get("minItems").getAsInt()
                                && data.size() <= rule.get("maxItems").getAsInt(),
                        "Invalid length at " + path);
                var prefix = rule.getAsJsonArray("prefixItems");
                for (int i = 0; i < data.size(); i++) {
                    var item =
                            prefix != null && i < prefix.size()
                                    ? prefix.get(i).getAsJsonObject()
                                    : rule.getAsJsonObject("items");
                    validate(item, data.get(i), path + "[" + i + "]");
                }
            }
            case "integer", "number" -> {
                double n = num(value);
                if (rule.get("type").getAsString().equals("integer"))
                    check(n == Math.rint(n), "Expected integer at " + path);
                if (rule.has("minimum"))
                    check(n >= rule.get("minimum").getAsDouble(), "Below minimum at " + path);
                if (rule.has("maximum"))
                    check(n <= rule.get("maximum").getAsDouble(), "Above maximum at " + path);
            }
            case "string" -> {
                check(
                        value instanceof JsonPrimitive p && p.isString(),
                        "Expected string at " + path);
                String v = value.getAsString();
                if (rule.has("minLength"))
                    check(
                            !v.isBlank() && v.length() >= rule.get("minLength").getAsInt(),
                            "Empty string at " + path);
                if (rule.has("maxLength"))
                    check(
                            v.length() <= rule.get("maxLength").getAsInt(),
                            "String too long at " + path);
                if (rule.has("pattern"))
                    check(
                            java.util.regex.Pattern.compile(rule.get("pattern").getAsString())
                                    .matcher(v)
                                    .find(),
                            "Invalid string at " + path);
            }
            default -> throw new IllegalStateException("Unknown schema at " + path);
        }
    }
}
