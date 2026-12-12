package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.patch.PatchPresence;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.BeanProperty;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.exc.InvalidDefinitionException;

/**
 * Reconstructs {@link PatchPresence} or an application wrapper from the same internal {@link
 * PresenceMarker}. Only the final constructor differs. Jackson converts the resolved payload once,
 * without binding or naming the wrapper components as JSON properties.
 *
 * <p>{@link #createContextual} captures the property's single {@code PatchPresence} type argument
 * as the inner {@link JavaType}. {@code present=false} yields {@link PatchPresence#omitted()};
 * {@code present=true} yields {@link PatchPresence#present(Object)} with the {@code value} member
 * read through the inner type. When the {@code value} member is absent or is JSON {@code null}, the
 * inner type's null value is used (for example {@code Optional.empty()} for an {@link
 * java.util.Optional} inner), so the tri-state never collapses under caller serialization
 * configuration.
 *
 * <p>The marker shape is strictly enforced: any input that is not an internal marker object with a
 * boolean or embedded {@code present} member (and only the {@code present}/{@code value} members)
 * fails loudly instead of silently reconstructing {@code Omitted()}.
 */
final class PatchPresenceDeserializer extends ValueDeserializer<Object> {

  private static final String INVALID_MARKER = "Invalid internal PatchPresence marker: ";
  private static final String PRESENT = "present";
  private static final String VALUE = "value";

  private final @Nullable JavaType inner;
  private final @Nullable PresenceWrapper layout;

  PatchPresenceDeserializer() {
    this(null, null);
  }

  PatchPresenceDeserializer(PresenceWrapper layout) {
    this(null, layout);
  }

  private PatchPresenceDeserializer(@Nullable JavaType inner, @Nullable PresenceWrapper layout) {
    this.layout = layout;
    this.inner = inner;
  }

  @Nullable PresenceWrapper layout() {
    return layout;
  }

  @Override
  public ValueDeserializer<?> createContextual(DeserializationContext ctxt, BeanProperty property) {
    JavaType contextualType = ctxt.getContextualType();
    JavaType resolvedInner =
        contextualType != null && contextualType.containedTypeCount() == 1
            ? contextualType.containedType(0)
            : ctxt.constructType(Object.class);
    return new PatchPresenceDeserializer(resolvedInner, layout);
  }

  @Override
  public Object deserialize(JsonParser parser, DeserializationContext ctxt) {
    JavaType innerType = inner != null ? inner : ctxt.constructType(Object.class);
    MarkerFields fields = readMarker(parser, ctxt, innerType);
    Object value =
        fields.present() && !fields.sawValue() ? nullValue(ctxt, innerType) : fields.value();
    if (layout == null) {
      return fields.present() ? PatchPresence.present(value) : PatchPresence.omitted();
    }
    if (fields.conversion() == null) {
      return ctxt.reportInputMismatch(innerType, "Expected an internal PATCH wrapper marker");
    }
    Object payload = fields.present() ? value : null;
    fields.conversion().converted(payload);
    try {
      return layout.construct(fields.present(), payload);
    } catch (ReflectiveOperationException failure) {
      return ctxt.handleInstantiationProblem(layout.creator().getDeclaringClass(), value, failure);
    }
  }

  private static MarkerFields readMarker(
      JsonParser parser, DeserializationContext ctxt, JavaType innerType) {
    if (!parser.isExpectedStartObjectToken()) {
      invalidMarker(ctxt, innerType, "expected an internal presence marker object");
    }
    PresenceMarker flag = null;
    boolean sawValue = false;
    Object rawValue = null;
    JsonToken token = parser.nextToken();
    while (token != JsonToken.END_OBJECT) {
      String name = parser.currentName();
      parser.nextToken();
      if (PRESENT.equals(name)) {
        flag = readFlag(parser, ctxt, innerType);
      } else if (VALUE.equals(name)) {
        sawValue = true;
        rawValue = readValueMember(parser, ctxt, innerType);
      } else {
        invalidMarker(ctxt, innerType, "unexpected member '" + name + "'");
      }
      token = parser.nextToken();
    }
    if (flag == null) {
      return ctxt.reportInputMismatch(innerType, INVALID_MARKER + "missing 'present' member");
    }
    return new MarkerFields(flag.present(), sawValue, rawValue, flag.conversion());
  }

  private static PresenceMarker readFlag(
      JsonParser parser, DeserializationContext ctxt, JavaType innerType) {
    if (parser.hasToken(JsonToken.VALUE_EMBEDDED_OBJECT)
        && parser.getEmbeddedObject() instanceof PresenceMarker marker) {
      return marker;
    }
    if (parser.hasToken(JsonToken.VALUE_TRUE) || parser.hasToken(JsonToken.VALUE_FALSE)) {
      return new PresenceMarker(parser.getBooleanValue(), null);
    }
    return ctxt.reportInputMismatch(
        innerType, INVALID_MARKER + "'present' must be a boolean or a wrapper marker");
  }

  private static @Nullable Object readValueMember(
      JsonParser parser, DeserializationContext context, JavaType innerType) {
    if (parser.currentToken() == JsonToken.VALUE_NULL) {
      return nullValue(context, innerType);
    }
    return context.readValue(parser, innerType);
  }

  private static void invalidMarker(
      DeserializationContext context, JavaType innerType, String detail) {
    context.reportInputMismatch(innerType, INVALID_MARKER + detail);
  }

  private static @Nullable Object nullValue(DeserializationContext context, JavaType innerType) {
    ValueDeserializer<Object> deserializer = context.findRootValueDeserializer(innerType);
    if (deserializer == null) {
      throw InvalidDefinitionException.from(
          (JsonParser) null,
          "Cannot deserialize the inner type of PatchPresence: " + innerType.toCanonical(),
          innerType);
    }
    return deserializer.getNullValue(context);
  }

  private record MarkerFields(
      boolean present,
      boolean sawValue,
      @Nullable Object value,
      PresenceMarker.@Nullable Conversion conversion) {}
}
