package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.annotation.JsonApiPatchPresence;
import com.kazforge.jsonapi.annotation.JsonApiPatchPresence.Flag;
import com.kazforge.jsonapi.annotation.JsonApiPatchPresence.Value;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.DeserializationConfig;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.introspect.AnnotatedMember;
import tools.jackson.databind.introspect.BeanPropertyDefinition;
import tools.jackson.databind.type.PlaceholderForType;
import tools.jackson.databind.type.TypeBindings;
import tools.jackson.databind.type.TypeFactory;
import tools.jackson.databind.util.ClassUtil;

/**
 * Creator and read access for one application wrapper, scoped to Jackson's configured deserializer
 * and resolved JavaType. The payload has already been converted by Jackson.
 */
record PresenceWrapper(Executable creator, Member flag, Member value, boolean flagFirst) {
  static boolean marked(JavaType type) {
    return type.getRawClass().isAnnotationPresent(JsonApiPatchPresence.class);
  }

  static @Nullable PresenceWrapper resolve(
      JavaType type,
      DeserializationConfig config,
      SerializationConfig serialization,
      BeanDescription.Supplier description) {
    Class<?> raw = type.getRawClass();
    if (type.containedTypeCount() != 1 || raw.getTypeParameters().length != 1) return null;
    var layout =
        raw.isRecord() ? forRecord(raw) : forClass(description.get(), config, serialization);
    if (layout != null && config.canOverrideAccessModifiers()) {
      ClassUtil.checkAndFixAccess(layout.creator(), false);
      ClassUtil.checkAndFixAccess(layout.flag(), false);
      ClassUtil.checkAndFixAccess(layout.value(), false);
    }
    return layout;
  }

  private static @Nullable PresenceWrapper forRecord(Class<?> raw) {
    RecordComponent[] components = raw.getRecordComponents();
    if (components.length != 2) return null;
    boolean first = components[0].isAnnotationPresent(Flag.class);
    RecordComponent flag = components[first ? 0 : 1];
    RecordComponent value = components[first ? 1 : 0];
    if (!flag.isAnnotationPresent(Flag.class)
        || flag.isAnnotationPresent(Value.class)
        || flag.getType() != boolean.class) return null;
    if (!value.isAnnotationPresent(Value.class)
        || value.isAnnotationPresent(Flag.class)
        || !value.getGenericType().equals(raw.getTypeParameters()[0])) return null;
    try {
      var constructor =
          raw.getDeclaredConstructor(components[0].getType(), components[1].getType());
      return new PresenceWrapper(constructor, flag.getAccessor(), value.getAccessor(), first);
    } catch (NoSuchMethodException e) {
      throw new IllegalStateException("Missing canonical presence record constructor", e);
    }
  }

  private static @Nullable PresenceWrapper forClass(
      BeanDescription bean, DeserializationConfig config, SerializationConfig serialization) {
    Class<?> raw = bean.getBeanClass();
    if (Modifier.isAbstract(raw.getModifiers())
        || hasMutableState(raw)
        || !hasSingleCreator(bean)
        || config.getAnnotationIntrospector().findPOJOBuilder(config, bean.getClassInfo()) != null)
      return null;
    var creators = bean.getPotentialCreators();
    if (!creators.hasExplicitPropertiesBased() || !creators.getExplicitDelegating().isEmpty())
      return null;
    var selected = creators.propertiesBased;
    if (selected.paramCount() != 2 || !selected.isAnnotated()) return null;
    // Jackson can drop final fields from the deserialization view. Pair the selected
    // creator parameters with readable properties by their configured external names.
    var introspector = serialization.classIntrospectorInstance();
    var type = bean.getType();
    var readers =
        introspector
            .introspectForSerialization(type, introspector.introspectClassAnnotations(type))
            .findProperties();
    var properties = bean.findProperties();
    if (readers.size() != 2 || properties.size() != 2 || bean.findAnySetterAccessor() != null)
      return null;
    Executable creator = (Executable) selected.creator().getMember();
    var first = match(properties.getFirst(), creator, readers);
    var second = match(properties.getLast(), creator, readers);
    if (first == null || second == null || first.index() == second.index()) return null;
    boolean firstFlag = first.reader().hasAnnotation(Flag.class);
    var flag = firstFlag ? first : second;
    var value = firstFlag ? second : first;
    var types = config.getTypeFactory();
    if (!hasRoles(flag.reader(), value.reader(), type, types)
        || !validSignature(creator, type, flag.index(), types)) return null;
    return new PresenceWrapper(
        creator, flag.reader().getMember(), value.reader().getMember(), flag.index() == 0);
  }

  // Jackson may prefer an annotated constructor over an equally explicit factory.
  private static boolean hasSingleCreator(BeanDescription bean) {
    return Stream.concat(
                bean.getConstructorsWithMode().stream(), bean.getFactoryMethodsWithMode().stream())
            .filter(candidate -> candidate.metadata != null)
            .count()
        == 1;
  }

  private record Property(int index, AnnotatedMember reader) {}

  private static @Nullable Property match(
      BeanPropertyDefinition input, Member creator, List<BeanPropertyDefinition> readers) {
    var param = input.getConstructorParameter();
    if (param == null || !creator.equals(param.getMember()) || input.hasSetter()) return null;
    for (var property : readers) {
      var accessor = property.getAccessor();
      if (input.getFullName().equals(property.getFullName())
          && accessor != null
          && accessor.getType().equals(param.getType())) {
        return new Property(param.getIndex(), accessor);
      }
    }
    return null;
  }

  private static boolean hasMutableState(Class<?> raw) {
    for (Class<?> current = raw; current != null; current = current.getSuperclass()) {
      for (Field field : current.getDeclaredFields()) {
        if (!Modifier.isStatic(field.getModifiers()) && !Modifier.isFinal(field.getModifiers()))
          return true;
      }
    }
    return false;
  }

  private static boolean hasRoles(
      AnnotatedMember bit, AnnotatedMember payload, JavaType type, TypeFactory types) {
    if (!bit.hasAnnotation(Flag.class)
        || bit.hasAnnotation(Value.class)
        || bit.getRawType() != boolean.class) return false;
    if (!payload.hasAnnotation(Value.class) || payload.hasAnnotation(Flag.class)) return false;
    if (!payload.getType().equals(type.containedType(0))
        || !(ResolvedTypeSupport.genericMemberType(payload) instanceof TypeVariable<?> variable)
        || variable.getGenericDeclaration() != payload.getDeclaringClass()) return false;
    if (payload.getDeclaringClass() == type.getRawClass()) return true;

    // Resolve Base<X> symbolically so Wrapper<T> extends Base<T> forwards the parameter
    // while Base<String> cannot pass just because this request uses Wrapper<String>.
    var parameter = new PlaceholderForType(0);
    var wrapper = types.constructParametricType(type.getRawClass(), parameter);
    var base = wrapper.findSuperType(payload.getDeclaringClass());
    return base != null && parameter.equals(base.getBindings().findBoundType(variable.getName()));
  }

  // Test the signature as declared too. Field<String> must not make a specialized factory
  // appear generic. A static factory owns a distinct type variable, e.g. <U> Field<U> of(U,
  // boolean).
  private static boolean validSignature(
      Executable creator, JavaType type, int flagIndex, TypeFactory types) {
    Class<?> raw = type.getRawClass();
    Type[] args = creator.getGenericParameterTypes();
    if (args[flagIndex] != boolean.class) return false;
    Type payload = args[1 - flagIndex];
    if (creator instanceof Constructor<?>) return raw.getTypeParameters()[0].equals(payload);
    Method method = (Method) creator;
    if (!Modifier.isStatic(method.getModifiers()) || method.getTypeParameters().length != 1)
      return false;
    var variable = method.getTypeParameters()[0];
    if (!variable.equals(payload)
        || !(method.getGenericReturnType() instanceof ParameterizedType result)) return false;
    return result.getRawType() == raw
        && variable.equals(result.getActualTypeArguments()[0])
        && bounds(variable, type, types).equals(bounds(raw.getTypeParameters()[0], type, types));
  }

  // Method and class variables have different owners, even for equivalent recursive bounds.
  private static List<JavaType> bounds(TypeVariable<?> variable, JavaType type, TypeFactory types) {
    var bindings = TypeBindings.create(List.of(variable.getName()), List.of(type.containedType(0)));
    return Arrays.stream(variable.getBounds())
        .map(bound -> types.resolveMemberType(bound, bindings))
        .toList();
  }

  Object construct(boolean present, @Nullable Object payload) throws ReflectiveOperationException {
    @Nullable Object[] args =
        flagFirst
            ? new @Nullable Object[] {present, payload}
            : new @Nullable Object[] {payload, present};
    return creator instanceof Constructor<?> constructor
        ? constructor.newInstance(args)
        : ((Method) creator).invoke(null, args);
  }

  PresenceMarker read(Object instance) {
    try {
      return new PresenceMarker(
          (boolean) Objects.requireNonNull(read(flag, instance)), read(value, instance));
    } catch (ReflectiveOperationException e) {
      throw new IllegalArgumentException("Cannot read PATCH presence wrapper", e);
    }
  }

  private static @Nullable Object read(Member reader, Object instance)
      throws ReflectiveOperationException {
    return reader instanceof Method getter
        ? getter.invoke(instance)
        : ((Field) reader).get(instance);
  }
}
