package com.termux.app.terminal;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.TermuxActivity;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TextStyle;
import com.termux.view.TerminalView;

import java.io.File;
import java.lang.ref.WeakReference;

/**
 * Applies an optional background image behind the terminal text.
 *
 * This is a deliberately self-contained add-on so that this fork stays easy to rebase on upstream:
 * it adds no code to the {@code terminal-view} or {@code termux-shared} modules and is hooked in
 * from a single call in {@link TermuxTerminalSessionActivityClient#updateBackgroundColor()}.
 *
 * Behaviour:
 * <ul>
 *   <li>The image is read from {@code ~/.termux/background.png}. Any format that
 *       {@link BitmapFactory} can decode works (png, jpg, webp, ...), the file name is just a
 *       convention, exactly like {@code font.ttf} and {@code colors.properties}.</li>
 *   <li>It is drawn center cropped ("cover") straight from the decoded bitmap in
 *       {@link Drawable#draw(Canvas)}, so the aspect ratio stays correct when the view is resized
 *       (rotation, split screen, soft keyboard) without re-applying anything.</li>
 *   <li>The decode is bounded by {@link #MAX_DECODED_PIXELS}, so a very large wallpaper cannot
 *       exhaust the heap.</li>
 *   <li>A translucent layer of the terminal background color is painted over the image so that
 *       text stays readable. Its opacity can be tuned with the {@code background-image-dim} key in
 *       {@code termux.properties}: {@code 0.0} shows the image as is, {@code 1.0} hides it
 *       completely, and the default is {@value #DEFAULT_DIM}.</li>
 *   <li>When the file does not exist the view background is left unset, which is precisely the
 *       upstream behaviour, so users who don't use this feature see no change at all.</li>
 * </ul>
 *
 * Bitmaps are never {@link Bitmap#recycle()d} explicitly: the previous background drawable may
 * still reference the old bitmap when a new one is applied, so recycling is left to the GC.
 */
public final class TermuxBackgroundImage {

    private static final String LOG_TAG = "TermuxBackgroundImage";

    /** Name of the background image file inside the Termux data home directory ({@code ~/.termux}). */
    public static final String BACKGROUND_IMAGE_FILE_NAME = "background.png";

    /** The {@code termux.properties} key that controls how much the image is dimmed by the terminal background color. */
    public static final String KEY_BACKGROUND_IMAGE_DIM = "background-image-dim";

    /** Default dim, keeping the image visible while terminal text stays readable. */
    public static final float DEFAULT_DIM = 0.55f;

    /** Upper bound for the decoded bitmap, to keep peak memory usage sane on low end devices. */
    private static final int MAX_DECODED_PIXELS = 8_000_000;

    /** Decoded bitmap cache, only one background image is needed at a time. */
    @Nullable private static Bitmap mCachedBitmap;
    @Nullable private static String mCachedPath;
    private static long mCachedLastModified;

    /** The view the current background is installed on, and the signature of what was installed. */
    @Nullable private static WeakReference<TerminalView> mAppliedView;
    @Nullable private static String mAppliedSignature;

    private TermuxBackgroundImage() {
    }

    /**
     * Get the {@link File} that the background image is read from.
     *
     * @return Returns the {@link File} instance, which may not exist.
     */
    @NonNull
    public static File getBackgroundImageFile() {
        return new File(TermuxConstants.TERMUX_DATA_HOME_DIR, BACKGROUND_IMAGE_FILE_NAME);
    }

    /**
     * Apply the background image to the terminal view of the {@link TermuxActivity}, or reset the
     * view background to upstream behaviour when no image is available.
     *
     * @param activity The {@link TermuxActivity} whose terminal view should be updated.
     */
    public static void apply(@NonNull TermuxActivity activity) {
        TerminalView terminalView = activity.getTerminalView();
        if (terminalView == null) return;

        File imageFile = getBackgroundImageFile();
        if (!imageFile.isFile() || imageFile.length() == 0) {
            // No background image configured, restore the plain upstream look and let the decoded
            // bitmap be garbage collected instead of keeping it in the static cache.
            mCachedBitmap = null;
            mCachedPath = null;
            mCachedLastModified = 0;
            if (isAppliedTo(terminalView)) {
                mAppliedView = null;
                mAppliedSignature = null;
                terminalView.setBackground(null);
            }
            return;
        }

        int dimAlpha = Math.round(getDim(activity) * 255f);
        // The terminal background color is part of the signature too, since it is used as the dim
        // overlay color, so a colors.properties change must rebuild the drawable as well.
        int backgroundColor = getTerminalBackgroundColor(activity);
        String signature = imageFile.getPath() + ':' + imageFile.lastModified() + ':' + imageFile.length()
            + ':' + dimAlpha + ':' + backgroundColor;

        // The signature is tied to the view instance, so that a recreated activity (new view) gets
        // the background applied again even when nothing else changed.
        if (isAppliedTo(terminalView) && signature.equals(mAppliedSignature)) return;

        Bitmap bitmap = decodeBitmap(imageFile);
        if (bitmap == null) {
            Logger.logWarn(LOG_TAG, "Failed to decode background image at \"" + imageFile.getAbsolutePath() + "\"");
            if (isAppliedTo(terminalView)) {
                mAppliedView = null;
                mAppliedSignature = null;
                terminalView.setBackground(null);
            }
            return;
        }

        try {
            terminalView.setBackground(createBackgroundDrawable(bitmap, backgroundColor, dimAlpha));
            mAppliedView = new WeakReference<>(terminalView);
            mAppliedSignature = signature;
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to apply background image", e);
        } catch (OutOfMemoryError e) {
            Logger.logError(LOG_TAG, "Out of memory while applying background image, ignoring it");
        }
    }

    private static boolean isAppliedTo(@NonNull TerminalView terminalView) {
        return mAppliedView != null && mAppliedView.get() == terminalView;
    }

    /**
     * Build a {@link LayerDrawable} with the image at the bottom and a translucent terminal
     * background color on top.
     */
    @NonNull
    private static Drawable createBackgroundDrawable(@NonNull Bitmap bitmap, int backgroundColor, int dimAlpha) {
        ColorDrawable overlayDrawable = new ColorDrawable(withAlpha(backgroundColor, dimAlpha));
        return new LayerDrawable(new Drawable[]{new BitmapCenterCropDrawable(bitmap), overlayDrawable});
    }

    /** Get the current terminal background color, used as the dim overlay color. */
    private static int getTerminalBackgroundColor(@NonNull TermuxActivity activity) {
        TerminalSession session = activity.getCurrentSession();
        if (session != null && session.getEmulator() != null) {
            return session.getEmulator().mColors.mCurrentColors[TextStyle.COLOR_INDEX_BACKGROUND];
        }
        return Color.BLACK;
    }

    /** Replace the alpha channel of {@code color} with {@code alpha}, keeping its RGB. */
    private static int withAlpha(int color, int alpha) {
        return (color & 0x00ffffff) | ((alpha & 0xff) << 24);
    }

    /**
     * Read the {@code background-image-dim} value from {@code termux.properties}, clamped to 0..1.
     *
     * Note that {@code cached} must be {@code false}: the in-memory properties cache only holds the
     * keys whitelisted in {@code TermuxPropertyConstants}, so an unregistered key would always read
     * as {@code null} from the cache and the option would silently have no effect.
     */
    private static float getDim(@NonNull TermuxActivity activity) {
        try {
            String value = activity.getProperties().getPropertyValue(KEY_BACKGROUND_IMAGE_DIM, null, false);
            if (value == null || value.trim().isEmpty()) return DEFAULT_DIM;
            float dim = Float.parseFloat(value.trim());
            if (Float.isNaN(dim)) return DEFAULT_DIM;
            return Math.max(0f, Math.min(1f, dim));
        } catch (Exception e) {
            return DEFAULT_DIM;
        }
    }

    /**
     * Decode the image, bounded by {@link #MAX_DECODED_PIXELS}.
     *
     * @return Returns the cached {@link Bitmap}, a freshly decoded one, or {@code null} if the file
     *         could not be decoded. The bitmap is owned by this class and must not be recycled.
     */
    @Nullable
    private static Bitmap decodeBitmap(@NonNull File imageFile) {
        long lastModified = imageFile.lastModified();
        if (mCachedBitmap != null && !mCachedBitmap.isRecycled()
            && imageFile.getPath().equals(mCachedPath) && lastModified == mCachedLastModified) {
            return mCachedBitmap;
        }

        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(imageFile.getPath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight);
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bitmap = BitmapFactory.decodeFile(imageFile.getPath(), options);
            if (bitmap == null) return null;

            mCachedBitmap = bitmap;
            mCachedPath = imageFile.getPath();
            mCachedLastModified = lastModified;
            return bitmap;
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to decode background image", e);
            return null;
        } catch (OutOfMemoryError e) {
            Logger.logError(LOG_TAG, "Out of memory while decoding background image, ignoring it");
            mCachedBitmap = null;
            mCachedPath = null;
            mCachedLastModified = 0;
            return null;
        }
    }

    /**
     * Calculate a power of two {@code inSampleSize} that keeps the decoded image within
     * {@link #MAX_DECODED_PIXELS}. This is applied before cropping, otherwise a huge wallpaper
     * would already have been decoded at full size and could exhaust the heap.
     */
    private static int calculateInSampleSize(int inWidth, int inHeight) {
        int inSampleSize = 1;
        while ((inWidth / inSampleSize) * (long) (inHeight / inSampleSize) > MAX_DECODED_PIXELS) {
            inSampleSize *= 2;
            // Guard against pathological aspect ratios that would never fall below the budget.
            if (inWidth / inSampleSize == 0 || inHeight / inSampleSize == 0) break;
        }
        return inSampleSize;
    }

    /**
     * Draws a bitmap filling its bounds without distorting it: the source rectangle is cropped to
     * the bounds aspect ratio at draw time, so resizing the view never needs a re-apply.
     *
     * The reference geometry used to pick the cropped source region is only reset when the bounds
     * WIDTH changes and otherwise only grows. A purely height based re-crop would shift the visible
     * part of the image up and down whenever the view height changes for reasons unrelated to the
     * wallpaper, most visibly when the soft keyboard opens or closes.
     */
    private static final class BitmapCenterCropDrawable extends Drawable {

        private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final Bitmap mBitmap;
        private final Rect mSourceRect = new Rect();
        private final RectF mDestinationRect = new RectF();

        /** Geometry the crop is computed against, kept stable across height-only changes. */
        private int mReferenceWidth;
        private int mReferenceHeight;

        BitmapCenterCropDrawable(@NonNull Bitmap bitmap) {
            mBitmap = bitmap;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            int width = bounds.width();
            int height = bounds.height();
            if (width <= 0 || height <= 0 || mBitmap.isRecycled()) return;

            if (width != mReferenceWidth || height > mReferenceHeight) {
                mReferenceWidth = width;
                mReferenceHeight = height;
            }

            int sourceWidth = mBitmap.getWidth();
            int sourceHeight = mBitmap.getHeight();
            float targetAspectRatio = (float) mReferenceWidth / (float) mReferenceHeight;
            float sourceAspectRatio = (float) sourceWidth / (float) sourceHeight;

            if (sourceAspectRatio > targetAspectRatio) {
                int cropWidth = Math.max(1, Math.round(sourceHeight * targetAspectRatio));
                int left = (sourceWidth - cropWidth) / 2;
                mSourceRect.set(left, 0, left + cropWidth, sourceHeight);
            } else {
                int cropHeight = Math.max(1, Math.round(sourceWidth / targetAspectRatio));
                int top = (sourceHeight - cropHeight) / 2;
                mSourceRect.set(0, top, sourceWidth, top + cropHeight);
            }

            // Keep the reference aspect ratio and anchor the image at the top of the view, so a
            // shorter view (soft keyboard) only reveals less of the image instead of moving it.
            float destinationHeight = width / targetAspectRatio;
            mDestinationRect.set(bounds.left, bounds.top, bounds.left + width, bounds.top + destinationHeight);
            canvas.drawBitmap(mBitmap, mSourceRect, mDestinationRect, mPaint);
        }


        @Override
        public void setAlpha(int alpha) {
            mPaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            mPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

}
