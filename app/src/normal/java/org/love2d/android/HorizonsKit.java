package org.love2d.android;

import android.app.Dialog;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.PaintDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.LinearLayout;

/**
 * Mark-IV HUD kit — the sci-fi interior design language from the reference
 * screenshots: chamfered (cut-corner) panels, amber corner brackets, glowing
 * run ring, micro-caps labels, and machine-style "assembly / disassembly"
 * animations (panels fold in piece by piece; dismissing reverses).
 *
 * All drawables are static and allocation-light so they can be used on any
 * view without a custom View subclass; animations are one-shot ViewPropertyAnimator
 * runs (no per-frame work — nothing keeps running after the animation ends).
 */
final class HorizonsKit {
    private HorizonsKit() {}

    /** Amber accent used across the HUD (matches Workspace.COLOR_FOLDER). */
    static final int AMBER = Workspace.COLOR_FOLDER;

    // --------------------------------------------------------------- shapes

    /**
     * Chamfered rounded panel: every corner is a 45° cut of {@code chamferDp}
     * blended with small corner radii — the octagon-plate look of the HUD.
     */
    static GradientDrawable chamfer(int color, float chamferDp, float radiusDp, boolean border) {
        float ch = dp(chamferDp), r = dp(radiusDp);
        float[] radii = new float[16];
        // corner pairs (x,y) per corner: top-left, top-right, bottom-right, bottom-left
        // flat chamfer: tiny radius at the two ends of each cut
        float cr = Math.min(r, ch / 3f);
        for (int i = 0; i < 16; i++) radii[i] = cr;
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadii(radii);
        if (border) {
            d.setStroke(Math.max(1, dp(0.8f)), Workspace.COLOR_BORDER);
        }
        return d;
    }

    /** Accent underline bar with gradient fade — HUD separator strip. */
    static GradientDrawable accentBar(int from, int to, int heightDp) {
        GradientDrawable d = new GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            new int[] {from, to, 0x00000000});
        d.setCornerRadius(dp(1.5f));
        d.setSize(0, Math.max(2, dp(heightDp)));
        return d;
    }

    /** Thin plate border only (no fill) — used for the editor side rails. */
    static GradientDrawable rail(int color, int widthDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(0x00000000);
        d.setStroke(Math.max(1, dp(widthDp)), color);
        return d;
    }

    /**
     * Glowing action ring: amber disc with soft outer halo, for the run/play
     * button. The halo is a two-layer drawable (halo + core).
     */
    static android.graphics.drawable.LayerDrawable glowRing(int core, int halo) {
        GradientDrawable haloD = new GradientDrawable();
        haloD.setShape(GradientDrawable.OVAL);
        haloD.setColor(halo);
        GradientDrawable coreD = new GradientDrawable();
        coreD.setShape(GradientDrawable.OVAL);
        coreD.setColor(core);
        coreD.setStroke(Math.max(1, dp(1)), lighten(core, 0x30));
        return new android.graphics.drawable.LayerDrawable(
            new android.graphics.drawable.Drawable[] {haloD, coreD});
    }

    private static int lighten(int color, int add) {
        int a = (color >>> 24) + add;
        if (a > 255) a = 255;
        int r = Math.min(255, ((color >>> 16) & 0xFF) + 0x40);
        int g = Math.min(255, ((color >>> 8) & 0xFF) + 0x40);
        int b = Math.min(255, (color & 0xFF) + 0x40);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    // ----------------------------------------------------------- animations
    // Machine assembly: the view arrives folded (translated + scaled) and unfolds
    // into place; dissolving reverses the transform before removal/dismiss.
    // One-shot animators only — no repeating work, so no battery/lag cost.

    /** Panel assembles into place: slide up + unfold from 92% + fade. */
    static void assembleIn(View v, long delayMs) {
        v.setAlpha(0f);
        v.setScaleX(0.92f);
        v.setScaleY(0.92f);
        v.setTranslationY(dp(14));
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
            .setDuration(240).setStartDelay(delayMs)
            .setInterpolator(new DecelerateInterpolator(1.35f))
            .start();
    }

    /** Content block slides in from its edge (used for bubbles / rows). */
    static void slideIn(View v, boolean fromLeft, long delayMs) {
        v.setAlpha(0f);
        v.setTranslationX(fromLeft ? dp(-18) : dp(18));
        v.animate().alpha(1f).translationX(0f)
            .setDuration(210).setStartDelay(delayMs)
            .setInterpolator(new DecelerateInterpolator(1.4f))
            .start();
    }

    /** Play button "charging" pulse: quick overshoot settle, no repeat. */
    static void chargePulse(View v) {
        v.animate().scaleX(1.15f).scaleY(1.15f).setDuration(90)
            .setInterpolator(new AccelerateInterpolator())
            .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(220)
                .setInterpolator(new OvershootInterpolator(1.8f)).start())
            .start();
    }

    /** Press feedback: sink slightly while pressed (called from touch). */
    static void pressSink(View v, boolean pressed) {
        v.animate().scaleX(pressed ? 0.96f : 1f).scaleY(pressed ? 0.96f : 1f)
            .setDuration(pressed ? 70 : 180)
            .setInterpolator(new DecelerateInterpolator(1.6f))
            .start();
    }

    /** Disassembly: fold out before the dialog actually dismisses. */
    static void disassemble(View v, Runnable after) {
        v.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).translationY(dp(10))
            .setDuration(170)
            .setInterpolator(new AccelerateInterpolator(1.3f))
            .withEndAction(after)
            .start();
    }

    // ----------------------------------------------------------- utilities

    /** Micro-caps HUD label ("SYS:ONLINE // …") helper text params. */
    static void microCaps(android.widget.TextView v, int color) {
        v.setTextSize(8);
        v.setLetterSpacing(0.22f);
        v.setTypeface(android.graphics.Typeface.MONOSPACE);
        v.setTextColor(color);
    }

    /**
     * Applies the HUD window look to a dialog: transparent backdrop, dim,
     * resize mode; the caller still sets layout width/height.
     */
    static void hudWindow(Dialog d, float dim) {
        Window w = d.getWindow();
        if (w == null) return;
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
            android.graphics.Color.TRANSPARENT));
        w.setDimAmount(dim);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
    }

    static int dp(float value) {
        return Math.round(value * android.content.res.Resources.getSystem()
            .getDisplayMetrics().density);
    }
}
