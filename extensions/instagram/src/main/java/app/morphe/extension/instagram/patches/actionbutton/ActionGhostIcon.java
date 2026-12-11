/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.actionbutton;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Ghost action button icon: a 24 dp outline with Instagram's 2 dp stroke, a rounded dome head, two oval
 * eyes and a three-scallop hem. Tinted through {@link #setTint}, {@link #setTintList} or a color filter.
 */
public final class ActionGhostIcon extends Drawable {
    /** Also the pathData of {@code spookd_action_ghost.xml}, which the feed's resource-only icon slot uses. */
    public static final String PATH_DATA = "M4,21L4,11C4,6.582 7.582,3 12,3C16.418,3 20,6.582 20,11L20,21"
            + "Q17.333,18 14.667,21Q12,18 9.333,21Q6.667,18 4,21Z"
            + "M9.5,10C9.776,10 10,10.448 10,11C10,11.552 9.776,12 9.5,12C9.224,12 9,11.552 9,11C9,10.448 9.224,10 9.5,10Z"
            + "M14.5,10C14.776,10 15,10.448 15,11C15,11.552 14.776,12 14.5,12C14.224,12 14,11.552 14,11C14,10.448 14.224,10 14.5,10Z";
    static final float VIEWPORT = 24f;
    static final float STROKE = 2f;
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z]|-?(?:\\d+\\.?\\d*|\\.\\d+)");

    private final Path path = parse(PATH_DATA);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int size;
    private ColorStateList tint;
    // setAlpha's value, kept apart from the tint so a tint or state change cannot undo it.
    private int alpha = 255;

    /** {@code sizePx} is the intrinsic size, 24 dp at the caller's density. */
    public ActionGhostIcon(int sizePx) {
        size = sizePx;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(Color.BLACK);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        float scale = Math.min(bounds.width(), bounds.height()) / VIEWPORT;
        if (scale <= 0) return;
        int save = canvas.save();
        canvas.translate(bounds.exactCenterX() - VIEWPORT * scale / 2, bounds.exactCenterY() - VIEWPORT * scale / 2);
        canvas.scale(scale, scale);
        canvas.drawPath(path, paint);
        canvas.restoreToCount(save);
    }

    @Override
    public void setTintList(ColorStateList tint) {
        this.tint = tint;
        onStateChange(getState());
    }

    @Override
    public boolean isStateful() {
        return tint != null && tint.isStateful();
    }

    @Override
    protected boolean onStateChange(int[] state) {
        int color = tint == null ? Color.BLACK : tint.getColorForState(state, tint.getDefaultColor());
        int previous = paint.getColor();
        applyColor(color);
        if (paint.getColor() == previous) return false;
        invalidateSelf();
        return true;
    }

    /** The tint's own alpha scaled by setAlpha's. */
    private void applyColor(int color) {
        paint.setColor(color);
        paint.setAlpha(Color.alpha(color) * alpha / 255);
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
        int color = tint == null ? Color.BLACK : tint.getColorForState(getState(), tint.getDefaultColor());
        applyColor(color);
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return alpha;
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public int getIntrinsicWidth() {
        return size;
    }

    @Override
    public int getIntrinsicHeight() {
        return size;
    }

    /** Builds a path from absolute M, L, Q, C and Z path data; any other command is rejected. */
    static Path parse(String data) {
        List<String> tokens = new ArrayList<>();
        Matcher matcher = TOKEN.matcher(data);
        while (matcher.find()) tokens.add(matcher.group());
        Path path = new Path();
        char command = 0;
        int index = 0;
        while (index < tokens.size()) {
            String token = tokens.get(index);
            if (Character.isLetter(token.charAt(0))) {
                command = token.charAt(0);
                index++;
                if (command == 'Z') {
                    path.close();
                    continue;
                }
            }
            float[] values = new float[arity(command)];
            for (int i = 0; i < values.length; i++) values[i] = Float.parseFloat(tokens.get(index++));
            switch (command) {
                case 'M':
                    path.moveTo(values[0], values[1]);
                    // Further pairs after a move are lines.
                    command = 'L';
                    break;
                case 'L':
                    path.lineTo(values[0], values[1]);
                    break;
                case 'Q':
                    path.quadTo(values[0], values[1], values[2], values[3]);
                    break;
                default:
                    path.cubicTo(values[0], values[1], values[2], values[3], values[4], values[5]);
            }
        }
        return path;
    }

    private static int arity(char command) {
        switch (command) {
            case 'M':
            case 'L':
                return 2;
            case 'Q':
                return 4;
            case 'C':
                return 6;
            default:
                throw new IllegalArgumentException("Unsupported path command " + command);
        }
    }
}
