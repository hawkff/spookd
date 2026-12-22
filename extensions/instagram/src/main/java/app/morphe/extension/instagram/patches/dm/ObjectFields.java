/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.dm;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The object fields of Instagram's classes, for searches through objects whose field names are obfuscated. */
final class ObjectFields {
    private static final Map<Class<?>, List<Field>> fieldsByClass = new ConcurrentHashMap<>();

    private ObjectFields() { }

    /** The accessible instance fields that hold objects, inherited ones included; looked up once per class. */
    static List<Field> of(Class<?> type) {
        List<Field> cached = fieldsByClass.get(type);
        if (cached != null) return cached;
        List<Field> fields = new ArrayList<>();
        for (Class<?> c = type; c != null && !isFramework(c); c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                field.setAccessible(true);
                fields.add(field);
            }
        }
        fields = Collections.unmodifiableList(fields);
        fieldsByClass.put(type, fields);
        return fields;
    }

    static boolean isFramework(Class<?> type) {
        String name = type.getName();
        return name.startsWith("java.") || name.startsWith("android.") || name.startsWith("kotlin.")
                || name.startsWith("androidx.");
    }
}
