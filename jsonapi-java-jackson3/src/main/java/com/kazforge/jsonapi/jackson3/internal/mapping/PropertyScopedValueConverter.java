package com.kazforge.jsonapi.jackson3.internal.mapping;

import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.PropertyName;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.deser.DeserializationContextExt;
import tools.jackson.databind.deser.SettableBeanProperty;
import tools.jackson.databind.deser.bean.BeanDeserializerBase;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.PropertyWriter;
import tools.jackson.databind.ser.SerializationContextExt;
import tools.jackson.databind.ser.ValueSerializerModifier;
import tools.jackson.databind.ser.bean.BeanSerializerBase;
import tools.jackson.databind.util.TokenBuffer;

/**
 * Converts values using the containing bean's configured property serializers and deserializers,
 * including their null handling. Callers attach any diagnostic locations.
 */
final class PropertyScopedValueConverter {

  private final JsonMapper mapper;
  private final JsonMapper serializationMapper;

  PropertyScopedValueConverter(JsonMapper mapper) {
    this.mapper = Objects.requireNonNull(mapper, "mapper");
    this.serializationMapper =
        mapper
            .rebuild()
            .addModule(new RawValuePropertyModule())
            .disable(SerializationFeature.WRAP_ROOT_VALUE)
            .build();
  }

  /**
   * Converts by type alone when Jackson has no matching property, or when the caller provides a
   * different target type, for example after unwrapping {@code PatchPresence}.
   */
  @Nullable Object convert(
      JavaType beanType,
      String wireName,
      JavaType declaredType,
      JavaType targetType,
      @Nullable Object rawValue) {
    SettableBeanProperty property = null;
    if (declaredType.equals(targetType)) {
      property = matchingProperty(beanType, wireName);
    }
    if (property == null) {
      return mapper.convertValue(rawValue, targetType);
    }
    return convert(property, rawValue);
  }

  /** Converts through a known, fully-contextualized property without a type-only fallback. */
  @Nullable Object convert(SettableBeanProperty property, @Nullable Object rawValue) {
    DeserializationContextExt context = mapper._deserializationContext();
    SerializationContextExt serializationContext = serializationMapper._serializationContext();
    try (TokenBuffer buffer = conversionBuffer(serializationContext)) {
      serializationContext.serializeValue(buffer, rawValue);
      try (JsonParser parser = buffer.asParser(context)) {
        context.assignParser(parser);
        parser.nextToken();
        return property.deserialize(parser, context);
      }
    }
  }

  /**
   * For bean serializers, writes the supplied value without reading the property again. Jackson's
   * property writer still decides whether to omit it or emit a value, including null. For other
   * serializers, {@code fallbackValue} is the value with any {@code Optional} unwrapped.
   */
  MemberConversion serialize(
      JavaType beanType,
      String wireName,
      Object sourceBean,
      @Nullable Object rawValue,
      @Nullable Object fallbackValue) {
    SerializerPropertyResolution resolution = matchingSerializerProperty(beanType, wireName);
    if (!resolution.beanSerializerAvailable()) {
      return MemberConversion.emitted(mapper.convertValue(fallbackValue, Object.class));
    }
    if (resolution.property() == null) {
      return MemberConversion.omitted();
    }
    BeanPropertyWriter property = Objects.requireNonNull(resolution.property());
    SerializationContextExt serializationContext = serializationMapper._serializationContext();
    try (TokenBuffer buffer = conversionBuffer(serializationContext)) {
      serializePropertyValue(property, sourceBean, rawValue, buffer, serializationContext);
      DeserializationContextExt deserializationContext = mapper._deserializationContext();
      try (JsonParser parser = buffer.asParser(deserializationContext)) {
        deserializationContext.assignParser(parser);
        JsonToken token = parser.nextToken();
        if (token == JsonToken.PROPERTY_NAME) {
          token = parser.nextToken();
        }
        if (token == null) {
          return MemberConversion.omitted();
        }
        return MemberConversion.emitted(deserializationContext.readValue(parser, Object.class));
      }
    } catch (RuntimeException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalStateException(
          "Failed to serialize property '" + wireName + "' through Jackson", e);
    }
  }

  private static void serializePropertyValue(
      BeanPropertyWriter property,
      Object sourceBean,
      @Nullable Object rawValue,
      TokenBuffer buffer,
      SerializationContextExt context) {
    RawValueBeanPropertyWriter rawValueProperty =
        property instanceof RawValueBeanPropertyWriter rawProperty
            ? rawProperty
            : new RawValueBeanPropertyWriter(property);
    rawValueProperty.serializeAsRawProperty(sourceBean, rawValue, buffer, context);
  }

  private TokenBuffer conversionBuffer(SerializationContextExt context) {
    TokenBuffer buffer = context.bufferForValueConversion();
    if (mapper.isEnabled(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)) {
      buffer.forceUseOfBigDecimal(true);
    }
    return buffer;
  }

  /**
   * Resolves the fully-contextualized {@link SettableBeanProperty} from the containing bean, or
   * {@code null} when the bean has no property-driven deserializer or the wire-named property is
   * absent.
   */
  private @Nullable SettableBeanProperty matchingProperty(JavaType beanType, String wireName) {
    DeserializationContextExt context = mapper._deserializationContext();
    ValueDeserializer<Object> root = context.findRootValueDeserializer(beanType);
    if (!(root instanceof BeanDeserializerBase bean)) {
      return null;
    }
    return bean.findProperty(PropertyName.construct(wireName));
  }

  /**
   * Resolves the fully-contextualized property writer from the containing bean. A bean serializer
   * without the requested writer means Jackson intentionally omitted the property; only a non-bean
   * serializer uses the ordinary conversion fallback.
   */
  private SerializerPropertyResolution matchingSerializerProperty(
      JavaType beanType, String wireName) {
    SerializationContextExt context = serializationMapper._serializationContext();
    ValueSerializer<Object> root = context.findRootValueSerializer(beanType);
    if (!(root instanceof BeanSerializerBase bean)) {
      return new SerializerPropertyResolution(false, null);
    }
    for (var iterator = bean.properties(); iterator.hasNext(); ) {
      PropertyWriter writer = iterator.next();
      if (writer instanceof BeanPropertyWriter property && property.getName().equals(wireName)) {
        return new SerializerPropertyResolution(true, property);
      }
    }
    return new SerializerPropertyResolution(true, null);
  }

  /**
   * Serializes {@code value} using the configured serializer for {@code declaredType}, preserving
   * generic {@link JavaType} information that {@code convertValue(value, Object.class)} would lose.
   */
  MemberConversion serializeDeclared(JavaType declaredType, Object value) {
    SerializationContextExt serializationContext = serializationMapper._serializationContext();
    ValueSerializer<Object> serializer =
        serializationContext.findTypedValueSerializer(declaredType, true);
    try (TokenBuffer buffer = conversionBuffer(serializationContext)) {
      serializer.serialize(value, buffer, serializationContext);
      DeserializationContextExt deserializationContext = mapper._deserializationContext();
      try (JsonParser parser = buffer.asParser(deserializationContext)) {
        deserializationContext.assignParser(parser);
        JsonToken token = parser.nextToken();
        if (token == null) {
          return MemberConversion.omitted();
        }
        return MemberConversion.emitted(deserializationContext.readValue(parser, Object.class));
      }
    } catch (RuntimeException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalStateException("Failed to serialize value through Jackson", e);
    }
  }

  private record SerializerPropertyResolution(
      boolean beanSerializerAvailable, @Nullable BeanPropertyWriter property) {}

  /** Registers raw-value-capable copies of Jackson's bean property writers. */
  private static final class RawValuePropertyModule extends SimpleModule {

    private RawValuePropertyModule() {
      super("jsonapi-java-raw-property-values");
      setSerializerModifier(new RawValuePropertyModifier());
    }

    private static final class RawValuePropertyModifier extends ValueSerializerModifier {

      @Override
      public List<BeanPropertyWriter> changeProperties(
          SerializationConfig config,
          BeanDescription.Supplier beanDescription,
          List<BeanPropertyWriter> properties) {
        for (int i = 0; i < properties.size(); i++) {
          BeanPropertyWriter property = properties.get(i);
          if (!property.isUnwrapping() && !(property instanceof RawValueBeanPropertyWriter)) {
            properties.set(i, new RawValueBeanPropertyWriter(property));
          }
        }
        return properties;
      }
    }
  }
}
