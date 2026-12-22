/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.crimera;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Utils;

public class ObjectBrowser {

    private static final int MAX_DISPLAY_LENGTH = 50;

    private static final int BLUE = 0xFF64B5F6;
    private static final int GREEN = 0xFF81C784;
    private static final int ORANGE = 0xFFFFB74D;
    private static final int LIGHT_GRAY = 0xFFCCCCCC;
    private static final int GRAY = 0xFF888888;

    /** The rows of one dialog, which its search box shows and hides by their search text. */
    private static final class Rows {
        final Context context;
        final LinearLayout container;
        private final Map<View, String> searchTexts = new LinkedHashMap<>();

        Rows(Context context) {
            this.context = context;
            container = new LinearLayout(context);
            container.setOrientation(LinearLayout.VERTICAL);
        }

        void add(View row, String searchText) {
            searchTexts.put(row, searchText);
            container.addView(row);
        }

        /** A row the search never hides. */
        void addError(String text) {
            TextView error = new TextView(context);
            error.setText(text);
            container.addView(error);
        }

        void addHeader(String text, int color, int topPadding, String searchText) {
            TextView header = label(context, text, color);
            header.setTypeface(null, Typeface.BOLD);
            header.setPadding(dpToPx(16), dpToPx(topPadding), dpToPx(16), dpToPx(8));
            add(header, searchText);
        }

        void show(String title, String searchHint) {
            LinearLayout mainContainer = new LinearLayout(context);
            mainContainer.setOrientation(LinearLayout.VERTICAL);

            EditText searchBox = new EditText(context);
            searchBox.setHint(searchHint);
            LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            searchParams.setMargins(dpToPx(16), dpToPx(8), dpToPx(16), dpToPx(8));
            mainContainer.addView(searchBox, searchParams);
            searchBox.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {}

                @Override
                public void afterTextChanged(Editable s) {
                    filter(s.toString().toLowerCase().trim());
                }
            });

            ScrollView scrollView = new ScrollView(context);
            scrollView.addView(container);
            mainContainer.addView(scrollView);

            new AlertDialog.Builder(context)
                    .setTitle(title)
                    .setView(mainContainer)
                    .setNeutralButton("Close", null)
                    .show();
        }

        private void filter(String query) {
            searchTexts.forEach((row, searchText) -> {
                boolean visible = query.isEmpty() || searchText.contains(query);
                row.setVisibility(visible ? View.VISIBLE : View.GONE);
            });
        }
    }

    public static void browseObject(Context context, Object obj) {
        try {
            if (context == null || obj == null) {
                Utils.showToastShort("Cannot browse null object");
                return;
            }

            showObjectDialog(context, obj, obj.getClass(), getClassName(obj.getClass()));
        } catch (Exception ex) {
            PikoUtils.logger(ex);
            Utils.showToastShort("Could not open object browser");
        }
    }

    private static void browseObject(Context context, Object obj, String path) {
        showObjectDialog(context, obj, obj.getClass(), path + "." + getClassName(obj.getClass()));
    }

    private static void browseClass(Context context, Class<?> clazz) {
        if (clazz.isPrimitive() || clazz == String.class) {
            Utils.showToastShort("Type: " + clazz.getSimpleName());
            return;
        }

        showObjectDialog(context, null, clazz, getClassName(clazz));
    }

    /** Lists the fields and methods of {@code clazz}, with the values of {@code obj} unless it is null. */
    private static void showObjectDialog(Context context, Object obj, Class<?> clazz, String title) {
        Rows rows = new Rows(context);
        addClassInfoSection(rows, clazz);

        rows.addHeader("━━ Fields ━━", BLUE, 16, "fields");
        Field[] fields = clazz.getDeclaredFields();
        List<Field> sortedFields = obj != null ? sortFieldsByNullLast(fields, obj) : Arrays.asList(fields);
        for (Field field : sortedFields) {
            try {
                field.setAccessible(true);
                rows.add(createFieldRow(context, field, obj, title), buildFieldSearchText(field, obj));
            } catch (Exception e) {
                rows.addError("Error reading field: " + field.getName());
            }
        }

        rows.addHeader("━━ Methods ━━", GREEN, 24, "methods");
        Method[] methods = clazz.getDeclaredMethods();
        Arrays.sort(methods, (m1, m2) -> {
            int params1 = m1.getParameterCount();
            int params2 = m2.getParameterCount();
            if (params1 == 0 && params2 > 0) return -1;
            if (params1 > 0 && params2 == 0) return 1;
            return m1.getName().compareTo(m2.getName());
        });
        for (Method method : methods) {
            try {
                method.setAccessible(true);
                rows.add(createMethodRow(context, method, obj, title), buildMethodSearchText(method));
            } catch (Exception e) {
                rows.addError("Error reading method: " + method.getName());
            }
        }

        rows.show(title, "Search fields and methods...");
    }

    private static TextView label(Context context, String text, int color) {
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextColor(color);
        return label;
    }

    private static TextView infoLabel(Context context, String text, int color) {
        TextView label = label(context, text, color);
        label.setTypeface(Typeface.MONOSPACE);
        label.setTextSize(11);
        return label;
    }

    private static TextView classLink(Context context, Class<?> clazz, String separator) {
        TextView link = infoLabel(context, getClassName(clazz) + separator, ORANGE);
        link.setOnClickListener(v -> browseClass(context, clazz));
        return link;
    }

    private static void addClassInfoSection(Rows rows, Class<?> clazz) {
        Context context = rows.context;
        LinearLayout infoContainer = new LinearLayout(context);
        infoContainer.setOrientation(LinearLayout.VERTICAL);
        infoContainer.setPadding(dpToPx(16), dpToPx(8), dpToPx(16), dpToPx(8));

        String packageName = clazz.getPackage() != null ? clazz.getPackage().getName() : "default";
        infoContainer.addView(infoLabel(context, "package: " + packageName, 0xFFAAAAAA));

        Class<?> superclass = clazz.getSuperclass();
        if (superclass != null && superclass != Object.class) {
            LinearLayout superRow = new LinearLayout(context);
            superRow.addView(infoLabel(context, "extends: ", GRAY));
            superRow.addView(classLink(context, superclass, ""));
            infoContainer.addView(superRow);
        }

        Class<?>[] interfaces = clazz.getInterfaces();
        if (interfaces.length > 0) {
            LinearLayout ifaceRow = new LinearLayout(context);
            ifaceRow.addView(infoLabel(context, "implements: ", GRAY));
            for (int i = 0; i < interfaces.length; i++) {
                ifaceRow.addView(classLink(context, interfaces[i], i < interfaces.length - 1 ? ", " : ""));
            }
            infoContainer.addView(ifaceRow);
        }

        rows.add(infoContainer, "class info package superclass interface extends implements");
    }

    private static View createFieldRow(Context context, Field field, Object obj, String parentPath) {
        Class<?> fieldType = field.getType();
        Object value = null;
        if (obj != null) {
            try {
                value = field.get(obj);
            } catch (IllegalAccessException e) {
                value = "<access denied>";
            }
        }

        final Object fieldValue = value;
        String fieldPath = parentPath + "." + field.getName();
        String prefix = field.getName() + " - ";
        String typeName = getTypeName(field);

        if (obj != null && fieldValue == null) {
            return itemRow(context, prefix + typeName + ": null", GRAY, null);
        }

        if (isPrimitiveOrWrapper(fieldType)) {
            if (obj == null) return itemRow(context, prefix + typeName, GRAY, null);
            return valueRow(context, prefix + typeName + ": " + getDisplayValue(fieldValue), fieldValue);
        }

        if (fieldType.isArray()) {
            String text = prefix + fieldType.getComponentType().getSimpleName() + "[]";
            if (obj == null) return itemRow(context, text + " ->", BLUE, v -> browseClass(context, fieldType));
            return itemRow(context, text + " (" + Array.getLength(fieldValue) + ") ->", BLUE,
                    v -> showArrayDialog(context, fieldValue, fieldPath));
        }

        if (List.class.isAssignableFrom(fieldType)) {
            String text = prefix + "List<" + getListItemTypeName(field) + ">";
            if (obj == null) return itemRow(context, text + " ->", GREEN, v -> browseClass(context, fieldType));
            List<?> list = (List<?>) fieldValue;
            return itemRow(context, text + " (" + list.size() + ") ->", GREEN,
                    v -> showItemsDialog(context, list, fieldPath, " (" + list.size() + " items)"));
        }

        if (obj == null) {
            return itemRow(context, prefix + typeName + " ->", ORANGE, v -> browseClass(context, fieldType));
        }
        return itemRow(context, prefix + getClassName(fieldType) + " ->", ORANGE,
                v -> browseObject(context, fieldValue, fieldPath));
    }

    private static TextView itemRow(Context context, String text, int color, View.OnClickListener onClick) {
        TextView row = label(context, text, color);
        row.setPadding(dpToPx(16), dpToPx(12), dpToPx(16), dpToPx(12));
        if (onClick != null) row.setOnClickListener(onClick);
        return row;
    }

    /** A row whose tap copies {@code value}. */
    private static TextView valueRow(Context context, String text, Object value) {
        TextView row = itemRow(context, text, LIGHT_GRAY, v -> {
            Utils.setClipboard(String.valueOf(value));
            Utils.showToastShort("Copied: " + value);
        });
        row.setTypeface(Typeface.MONOSPACE);
        return row;
    }

    private static View createMethodRow(Context context, Method method, Object obj, String parentPath) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dpToPx(16), dpToPx(8), dpToPx(16), dpToPx(8));

        String methodName = method.getName();
        Class<?> returnType = method.getReturnType();
        Class<?>[] params = method.getParameterTypes();
        boolean hasNoArgs = params.length == 0;

        LinearLayout headerRow = new LinearLayout(context);
        TextView methodNameLabel = label(context, methodName + (hasNoArgs ? "()" : "(...)") + ": ",
                hasNoArgs ? GREEN : LIGHT_GRAY);
        headerRow.addView(methodNameLabel);

        TextView returnTypeLabel = label(context, getClassName(returnType), ORANGE);
        returnTypeLabel.setTypeface(Typeface.MONOSPACE);
        returnTypeLabel.setOnClickListener(v -> browseClass(context, returnType));
        headerRow.addView(returnTypeLabel);

        row.addView(headerRow);

        if (params.length > 0) {
            LinearLayout paramsContainer = new LinearLayout(context);
            paramsContainer.setOrientation(LinearLayout.VERTICAL);
            paramsContainer.setPadding(dpToPx(16), dpToPx(4), 0, 0);

            for (int i = 0; i < params.length; i++) {
                Class<?> paramType = params[i];
                TextView paramLabel = label(context, "  param" + i + ": " + getClassName(paramType), BLUE);
                paramLabel.setTypeface(Typeface.MONOSPACE);
                paramLabel.setOnClickListener(v -> browseClass(context, paramType));
                paramsContainer.addView(paramLabel);
            }
            row.addView(paramsContainer);
        }

        // Click behavior - only if we have an object to invoke on
        if (hasNoArgs && obj != null) {
            methodNameLabel.setOnClickListener(v -> invoke(context, method, obj, parentPath + "." + methodName + "()"));
        }

        return row;
    }

    private static void invoke(Context context, Method method, Object obj, String resultPath) {
        String call = method.getName() + "()";
        Class<?> returnType = method.getReturnType();
        try {
            Object result = method.invoke(obj);
            if (returnType == void.class || returnType == Void.class) {
                Utils.showToastShort("Executed: " + call);
            } else if (result == null) {
                Utils.showToastShort(call + " = null");
            } else if (isPrimitiveOrWrapper(result.getClass())) {
                Utils.showToastShort(call + " = " + result);
                Utils.setClipboard(String.valueOf(result));
            } else {
                browseObject(context, result, resultPath);
            }
        } catch (Exception e) {
            Utils.showToastShort("Error: " + e.getMessage());
        }
    }

    private static void showArrayDialog(Context context, Object array, String parentPath) {
        List<Object> items = new ArrayList<>();
        for (int i = 0; i < Array.getLength(array); i++) items.add(Array.get(array, i));
        showItemsDialog(context, items, parentPath, " (Array)");
    }

    private static void showItemsDialog(Context context, List<?> items, String parentPath, String titleSuffix) {
        Rows rows = new Rows(context);
        for (int i = 0; i < items.size(); i++) {
            Object item = items.get(i);
            String index = "[" + i + "]";
            String prefix = index + " ";

            if (item == null) {
                rows.add(itemRow(context, prefix + "null", GRAY, null), prefix + "null");
            } else if (isPrimitiveOrWrapper(item.getClass())) {
                String text = prefix + item.getClass().getSimpleName() + ": " + getDisplayValue(item);
                rows.add(valueRow(context, text, item), prefix + String.valueOf(item).toLowerCase());
            } else {
                String className = getClassName(item.getClass());
                rows.add(itemRow(context, prefix + className + " ->", ORANGE,
                        v -> browseObject(context, item, parentPath + index)), prefix + className.toLowerCase());
            }
        }
        rows.show(parentPath + titleSuffix, "Search items...");
    }

    private static List<Field> sortFieldsByNullLast(Field[] fields, Object obj) {
        List<Field> list = new ArrayList<>(Arrays.asList(fields));
        Collections.sort(list, (f1, f2) -> {
            Object v1 = getFieldValueSafe(f1, obj);
            Object v2 = getFieldValueSafe(f2, obj);
            if (v1 == null && v2 != null) return 1;
            if (v1 != null && v2 == null) return -1;
            return 0;
        });
        return list;
    }

    private static Object getFieldValueSafe(Field field, Object obj) {
        try {
            field.setAccessible(true);
            return field.get(obj);
        } catch (Exception e) {
            return null;
        }
    }

    private static String buildFieldSearchText(Field field, Object obj) {
        StringBuilder sb = new StringBuilder();
        sb.append("field ").append(field.getName().toLowerCase());
        if (obj != null) {
            try {
                field.setAccessible(true);
                Object value = field.get(obj);
                if (value != null) {
                    sb.append(" ").append(String.valueOf(value).toLowerCase());
                }
            } catch (Exception ignored) {}
        }
        return sb.toString();
    }

    private static String buildMethodSearchText(Method method) {
        StringBuilder sb = new StringBuilder();
        sb.append("method ").append(method.getName().toLowerCase());
        sb.append(" ").append(getClassName(method.getReturnType()).toLowerCase());
        for (Parameter param : method.getParameters()) {
            sb.append(" ").append(getClassName(param.getType()).toLowerCase());
        }
        return sb.toString();
    }

    private static boolean isPrimitiveOrWrapper(Class<?> type) {
        return type.isPrimitive()
                || type == String.class
                || type == Integer.class
                || type == Long.class
                || type == Double.class
                || type == Float.class
                || type == Boolean.class
                || type == Byte.class
                || type == Short.class
                || type == Character.class;
    }

    private static String getClassName(Class<?> clazz) {
        if (clazz == null) return "void";
        String name = clazz.getSimpleName();
        if (name == null || name.isEmpty()) {
            name = clazz.getName();
            int lastDot = name.lastIndexOf('.');
            if (lastDot >= 0) {
                name = name.substring(lastDot + 1);
            }
        }
        return name;
    }

    private static String getTypeName(Field field) {
        Type genericType = field.getGenericType();
        if (genericType instanceof ParameterizedType) {
            ParameterizedType pt = (ParameterizedType) genericType;
            Type[] typeArgs = pt.getActualTypeArguments();
            if (typeArgs.length > 0) {
                StringBuilder sb = new StringBuilder("List<");
                for (int i = 0; i < typeArgs.length; i++) {
                    if (i > 0) sb.append(", ");
                    String argName = typeArgs[i].getTypeName();
                    int lastDot = argName.lastIndexOf('.');
                    if (lastDot >= 0) {
                        argName = argName.substring(lastDot + 1);
                    }
                    sb.append(argName);
                }
                sb.append(">");
                return sb.toString();
            }
        }
        return getClassName(field.getType());
    }

    private static String getListItemTypeName(Field field) {
        Type genericType = field.getGenericType();
        if (genericType instanceof ParameterizedType) {
            ParameterizedType pt = (ParameterizedType) genericType;
            Type[] typeArgs = pt.getActualTypeArguments();
            if (typeArgs.length > 0) {
                String name = typeArgs[0].getTypeName();
                int lastDot = name.lastIndexOf('.');
                if (lastDot > 0) {
                    return name.substring(lastDot + 1);
                }
                return name;
            }
        }
        return "?";
    }

    private static String getDisplayValue(Object value) {
        if (value == null) return "null";
        String str = String.valueOf(value);
        if (str.length() > MAX_DISPLAY_LENGTH) {
            return str.substring(0, MAX_DISPLAY_LENGTH) + "...";
        }
        return str;
    }

    private static int dpToPx(int dp) {
        return (int) (dp * 1.5f);
    }
}
