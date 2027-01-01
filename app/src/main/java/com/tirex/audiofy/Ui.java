package com.tirex.audiofy;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.OvalShape;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

/** Flat YouTube Music style widgets built on plain framework views. */
public final class Ui {

    private Ui() {}

    public static float dp(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    public static int dpi(Context c, float v) {
        return Math.round(dp(c, v));
    }

    public static int sp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, c.getResources().getDisplayMetrics()));
    }

    public static int lerpColor(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int aa = (int) (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t);
        int rr = (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int gg = (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bb = (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.argb(aa, rr, gg, bb);
    }

    public static GradientDrawable round(int fill, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        return g;
    }

    public static RippleDrawable rippleRound(int fill, int rippleColor, float radiusPx) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor),
                round(fill, radiusPx), round(0xFFFFFFFF, radiusPx));
    }

    public static RippleDrawable rippleCircle(int rippleColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), null,
                new ShapeDrawable(new OvalShape()));
    }

    public static TextView text(Context c, String s, float sizeSp, int color, boolean medium) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        if (medium) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    public static TextView bold(Context c, String s, float sizeSp, int color) {
        TextView t = text(c, s, sizeSp, color, false);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        return t;
    }

    public static View hairline(Context c, int color) {
        View v = new View(c);
        v.setBackgroundColor(color);
        v.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dpi(c, 0.6f))));
        return v;
    }

    public static void clipRounded(View v, final float radiusPx) {
        final float r = radiusPx;
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
        v.setClipToOutline(true);
    }

    // ------------------------------------------------------------------
    // IconView + buttons
    // ------------------------------------------------------------------

    public static class IconView extends View {
        private int kind;
        private int color;
        private int glyphPx;

        public IconView(Context c, int kind, int color) {
            super(c);
            this.kind = kind;
            this.color = color;
        }

        public void setKind(int k) { kind = k; invalidate(); }
        public void setColor(int c) { color = c; invalidate(); }
        public void setGlyphPx(int px) { glyphPx = px; invalidate(); }

        @Override
        protected void onDraw(Canvas canvas) {
            int size = glyphPx > 0 ? glyphPx : Math.min(getWidth(), getHeight());
            float l = (getWidth() - size) / 2f;
            float t = (getHeight() - size) / 2f;
            Icon.draw(canvas, kind, color, l, t, size);
        }
    }

    /** Bare icon button with a circular ripple. */
    public static IconView iconButton(Context c, int kind, int color, int rippleColor,
                                      int glyphDp, int touchDp, View.OnClickListener click) {
        IconView v = new IconView(c, kind, color);
        v.setGlyphPx(dpi(c, glyphDp));
        v.setBackground(rippleCircle(rippleColor));
        v.setClickable(true);
        v.setFocusable(true);
        if (click != null) v.setOnClickListener(click);
        v.setLayoutParams(new ViewGroup.LayoutParams(dpi(c, touchDp), dpi(c, touchDp)));
        return v;
    }

    /** Filled circle button (white play button with black glyph, YouTube Music style). */
    public static IconView solidIconButton(Context c, int kind, int iconColor, int bgColor, int rippleColor,
                                           int glyphDp, int sizeDp, View.OnClickListener click) {
        IconView v = new IconView(c, kind, iconColor);
        v.setGlyphPx(dpi(c, glyphDp));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(bgColor);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), bg,
                new ShapeDrawable(new OvalShape())));
        v.setClickable(true);
        v.setFocusable(true);
        if (click != null) v.setOnClickListener(click);
        v.setLayoutParams(new ViewGroup.LayoutParams(dpi(c, sizeDp), dpi(c, sizeDp)));
        return v;
    }

    /** Small red pill badge with white text (e.g. HRA). */
    public static TextView badge(Context c, String label, int bg, int fg) {
        TextView t = text(c, label, 10, fg, true);
        t.setLetterSpacing(0.06f);
        t.setPadding(dpi(c, 7), dpi(c, 3), dpi(c, 7), dpi(c, 3));
        t.setBackground(round(bg, dp(c, 5)));
        return t;
    }

    // ------------------------------------------------------------------
    // Seek bar / slider (thin track, round thumb)
    // ------------------------------------------------------------------

    public static class M3Slider extends View {
        public interface OnChange {
            void onChange(float p, boolean fromUser);
        }

        private float progress;
        private boolean dragging;
        private int activeColor, inactiveColor, thumbColor;
        private float pad;
        private OnChange onChange;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public M3Slider(Context c, int activeColor, int inactiveColor, int thumbColor) {
            super(c);
            this.activeColor = activeColor;
            this.inactiveColor = inactiveColor;
            this.thumbColor = thumbColor;
            setClickable(true);
        }

        public void setColors(int active, int inactive, int thumb) {
            activeColor = active;
            inactiveColor = inactive;
            thumbColor = thumb;
            invalidate();
        }

        public void setOnChange(OnChange l) { onChange = l; }
        public void setProgress(float p) { progress = Math.max(0f, Math.min(1f, p)); invalidate(); }
        public float getProgress() { return progress; }
        public boolean isDragging() { return dragging; }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            int h = resolveSize(dpi(getContext(), 36), hSpec);
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            Context c = getContext();
            float cy = getHeight() / 2f;
            float thumbR = dp(c, dragging ? 8f : 5.5f);
            pad = thumbR + dp(c, 2);
            float x0 = pad;
            float x1 = getWidth() - pad;
            if (x1 <= x0) return;
            float w = x1 - x0;
            float th = dp(c, 3.5f);
            float ty = cy - th / 2f;

            paint.setColor(inactiveColor);
            rect.set(x0, ty, x1, ty + th);
            canvas.drawRoundRect(rect, th / 2f, th / 2f, paint);

            float tx = x0 + w * progress;
            paint.setColor(activeColor);
            rect.set(x0, ty, Math.max(x0 + th, tx), ty + th);
            canvas.drawRoundRect(rect, th / 2f, th / 2f, paint);

            paint.setColor(thumbColor);
            canvas.drawCircle(tx, cy, thumbR, paint);
        }

        private void update(float x) {
            float x0 = pad > 0 ? pad : getWidth() * 0.07f;
            float x1 = getWidth() - x0;
            float p = (x - x0) / Math.max(1f, x1 - x0);
            progress = Math.max(0f, Math.min(1f, p));
            invalidate();
            if (onChange != null) onChange.onChange(progress, true);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    update(e.getX());
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging) update(e.getX());
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) {
                        dragging = false;
                        if (e.getActionMasked() == MotionEvent.ACTION_UP) update(e.getX());
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                        invalidate();
                    }
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        }
    }

    // ------------------------------------------------------------------
    // Material-style switch
    // ------------------------------------------------------------------

    public static class M3Switch extends View {
        public interface OnChecked {
            void onChecked(boolean checked);
        }

        private boolean checked;
        private float anim;
        private OnChecked listener;
        private int onTrack, offTrack, thumbColor;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public M3Switch(Context c, int onTrack, int offTrack, int thumbColor) {
            super(c);
            this.onTrack = onTrack;
            this.offTrack = offTrack;
            this.thumbColor = thumbColor;
            setClickable(true);
            setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!isEnabled()) return;
                    checked = !checked;
                    animateTo(checked ? 1f : 0f);
                    if (listener != null) listener.onChecked(checked);
                }
            });
        }

        public void setOnChecked(OnChecked l) { listener = l; }

        public void setChecked(boolean c) {
            if (checked == c) return;
            checked = c;
            animateTo(c ? 1f : 0f);
        }

        public boolean isChecked() { return checked; }

        private void animateTo(float target) {
            ValueAnimator va = ValueAnimator.ofFloat(anim, target);
            va.setDuration(180);
            va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    anim = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            va.start();
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            setMeasuredDimension(dpi(getContext(), 46), dpi(getContext(), 28));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            Context c = getContext();
            float w = getWidth(), h = getHeight();
            float t = anim;
            float radius = h / 2f;
            paint.setColor(lerpColor(offTrack, onTrack, t));
            rect.set(0, 0, w, h);
            canvas.drawRoundRect(rect, radius, radius, paint);

            float r = dp(c, 10) + dp(c, 2) * t;
            float cx = dp(c, 14) + (w - dp(c, 28)) * t;
            float cy = h / 2f;
            paint.setColor(thumbColor);
            canvas.drawCircle(cx, cy, r, paint);
        }
    }

    // ------------------------------------------------------------------
    // Filter chip (YouTube Music pill)
    // ------------------------------------------------------------------

    public static class Chip extends TextView {
        private boolean checked;
        private Theme.Scheme cs;

        public Chip(Context c, Theme.Scheme cs, String label) {
            super(c);
            this.cs = cs;
            setText(label);
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            setIncludeFontPadding(false);
            setGravity(Gravity.CENTER);
            setPadding(dpi(c, 14), dpi(c, 8), dpi(c, 14), dpi(c, 8));
            setClickable(true);
            setFocusable(true);
            style();
        }

        public void setChecked(boolean v) {
            if (checked == v) return;
            checked = v;
            style();
        }

        public boolean isChecked() { return checked; }

        private void style() {
            Context c = getContext();
            if (checked) {
                setTextColor(cs.chipSelText);
                setBackground(rippleRound(cs.bgChipSel, cs.ripple, dp(c, 8)));
            } else {
                setTextColor(cs.textPrimary);
                setBackground(rippleRound(cs.bgChip, cs.ripple, dp(c, 8)));
            }
        }
    }

    // ------------------------------------------------------------------
    // Artwork helpers
    // ------------------------------------------------------------------

    public static class ArtPlaceholder extends Drawable {
        private final int bgColor, iconColor;
        private final float radius;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public ArtPlaceholder(int bgColor, int iconColor, float radiusPx) {
            this.bgColor = bgColor;
            this.iconColor = iconColor;
            this.radius = radiusPx;
        }

        @Override
        public void draw(Canvas canvas) {
            rect.set(getBounds());
            paint.setColor(bgColor);
            canvas.drawRoundRect(rect, radius, radius, paint);
            float size = Math.min(rect.width(), rect.height()) * 0.42f;
            float cx = rect.centerX(), cy = rect.centerY();
            Icon.draw(canvas, Icon.NOTE, iconColor, cx - size / 2f, cy - size / 2f, size);
        }

        @Override
        public void setAlpha(int alpha) {}

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {}

        @Override
        public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** ImageView that clips its content (bitmap or placeholder) to a rounded rect. */
    public static class RoundedImageView extends ImageView {
        private final float radius;
        private final Path clip = new Path();
        private final RectF rect = new RectF();

        public RoundedImageView(Context c, float radiusPx) {
            super(c);
            this.radius = radiusPx;
            setScaleType(ScaleType.CENTER_CROP);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            clip.reset();
            rect.set(0, 0, w, h);
            clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
            int save = canvas.save();
            canvas.clipPath(clip);
            super.onDraw(canvas);
            canvas.restoreToCount(save);
        }
    }

    /** Rounded square artwork (width becomes height). */
    public static class SquareRoundedImageView extends RoundedImageView {
        public SquareRoundedImageView(Context c, float radiusPx) {
            super(c, radiusPx);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec);
            if (w <= 0) w = dpi(getContext(), 120);
            setMeasuredDimension(w, w);
        }
    }
}
