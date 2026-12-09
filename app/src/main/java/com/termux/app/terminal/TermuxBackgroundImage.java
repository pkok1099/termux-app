package com.termux.app.terminal;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.util.DisplayMetrics;
import android.view.Gravity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.TermuxActivity;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TextStyle;
import com.termux.view.TerminalView;

import java.io.File;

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
 *   <li>The image is center-cropped (cover semantics) to the terminal view size and is already
 *       down-sampled while decoding, so large wallpapers don't blow up the heap.</li>
 *   <li>A translucent layer of the terminal background color is painted over the image so that
 *       text stays readable. Its opacity can be tuned with the {@code background-image-dim} key in
 *       {@code termux.properties}: {@code 0.0} shows the image as is, {@code 1.0} hides it
 *       completely, and the default is {@value #DEFAULT_DIM}.</li>
 *   <li>When the file does not exist the view background is left unset, which is precisely the
 *       upstream behaviour, so users who don't use this feature see no change at all.</li>
 * </ul>
 */
public final class TermuxBackgroundImage {

    private static final String LOG_TAG = "TermuxBackgroundImage";

    /** Name of the background image file inside the Termux data home directory ({@code ~/.termux}). */
    public static final String BACKGROUND_IMAGE_FILE_NAME = "background.png";

    /** The {@code termux.properties} key that controls how much the image is dimmed by the terminal background color. */
    public static final String KEY_BACKGROUND_IMAGE_DIM = "background-image-dim";

    /** Default dim, keeping the image visible while terminal text stays readable. */
    public static final float DEFAULT_DIM = 0.55f;

    /** Upper bound for the decoded bitmap, to keep memory usage sane on low end devices. */
    private static final int MAX_DECODED_PIXELS = 4_000_000;

    /** Bitmap cache, only one background image is needed at a time. */
    @Nullable private static Bitmap mCachedBitmap;
    @Nullable private static String mCachedPath;
    private static long mCachedLastModified;
    private static int mCachedWidth;
    private static int mCachedHeight;

    /** Signature of the last background that was applied, so unchanged backgrounds are not re-applied. */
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
            // No background image configured, restore the plain upstream look.
            if (mAppliedSignature != null) {
                mAppliedSignature = null;
                recycleCachedBitmap();
                terminalView.setBackground(null);
            }
            return;
        }

        int width = terminalView.getWidth();
        int height = terminalView.getHeight();
        if (width <= 0 || height <= 0) {
            // View not laid out yet, fall back to the screen size so that the decode cache is not
            // populated with bogus dimensions.
            DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
            width = metrics.widthPixels;
            height = metrics.heightPixels;
        }
        if (width <= 0 || height <= 0) return;

        float dim = getDim(activity);
        // The terminal background color is part of the signature too, since it is used as the dim
        // overlay color, so a colors.properties change must rebuild the drawable as well.
        int backgroundColor = getTerminalBackgroundColor(activity);
        String signature = imageFile.getPath() + ':' + imageFile.lastModified() + ':' + imageFile.length()
            + ':' + width + 'x' + height + ':' + dim + ':' + backgroundColor;
        if (signature.equals(mAppliedSignature)) return;

        Bitmap bitmap = decodeCoverBitmap(imageFile, width, height);
        if (bitmap == null) {
            Logger.logWarn(LOG_TAG, "Failed to decode background image at \"" + imageFile.getAbsolutePath() + "\"");
            if (mAppliedSignature != null) {
                mAppliedSignature = null;
                terminalView.setBackground(null);
            }
            return;
        }

        try {
            terminalView.setBackground(createBackgroundDrawable(activity, bitmap, backgroundColor, dim));
            mAppliedSignature = signature;
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to apply background image", e);
        }
    }

    /**
     * Build a {@link LayerDrawable} with the image at the bottom and a translucent terminal
     * background color on top.
     */
    @NonNull
    private static Drawable createBackgroundDrawable(@NonNull TermuxActivity activity, @NonNull Bitmap bitmap,
                                                     int backgroundColor, float dim) {
        BitmapDrawable imageDrawable = new BitmapDrawable(activity.getResources(), bitmap);
        // The bitmap has already been center cropped to the view aspect ratio, so filling the
        // bounds keeps the aspect ratio intact.
        imageDrawable.setGravity(Gravity.FILL);
        imageDrawable.setFilterBitmap(true);

        ColorDrawable overlayDrawable = new ColorDrawable(
            withAlpha(backgroundColor, Math.round(Math.max(0f, Math.min(1f, dim)) * 255f)));

        return new LayerDrawable(new Drawable[]{imageDrawable, overlayDrawable});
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
     */
    private static float getDim(@NonNull TermuxActivity activity) {
        try {
            String value = activity.getProperties().getPropertyValue(KEY_BACKGROUND_IMAGE_DIM, null, true);
            if (value == null || value.trim().isEmpty()) return DEFAULT_DIM;
            float dim = Float.parseFloat(value.trim());
            if (Float.isNaN(dim)) return DEFAULT_DIM;
            return Math.max(0f, Math.min(1f, dim));
        } catch (Exception e) {
            return DEFAULT_DIM;
        }
    }

    /**
     * Decode the image, center cropped to the requested aspect ratio and scaled down to a sane size.
     *
     * @return Returns the {@link Bitmap} to draw, or {@code null} if the file could not be decoded.
     *         The returned bitmap is owned by this class and must not be recycled by the caller.
     */
    @Nullable
    private static Bitmap decodeCoverBitmap(@NonNull File imageFile, int width, int height) {
        long lastModified = imageFile.lastModified();
        if (mCachedBitmap != null && imageFile.getPath().equals(mCachedPath)
            && lastModified == mCachedLastModified && width == mCachedWidth && height == mCachedHeight) {
            return mCachedBitmap;
        }

        recycleCachedBitmap();

        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(imageFile.getPath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, width, height);
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap decoded = BitmapFactory.decodeFile(imageFile.getPath(), options);
            if (decoded == null) return null;

            Bitmap result = centerCropAndScale(decoded, width, height);
            if (result != decoded) decoded.recycle();

            mCachedBitmap = result;
            mCachedPath = imageFile.getPath();
            mCachedLastModified = lastModified;
            mCachedWidth = width;
            mCachedHeight = height;
            return result;
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to decode background image", e);
            return null;
        } catch (OutOfMemoryError e) {
            Logger.logError(LOG_TAG, "Out of memory while decoding background image, ignoring it");
            recycleCachedBitmap();
            return null;
        }
    }

    /** Crop the source to the target aspect ratio (cover) and scale it down if it is too large. */
    @NonNull
    private static Bitmap centerCropAndScale(@NonNull Bitmap source, int width, int height) {
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        float targetAspect = (float) width / (float) height;
        float sourceAspect = (float) sourceWidth / (float) sourceHeight;

        int cropWidth;
        int cropHeight;
        if (sourceAspect > targetAspect) {
            cropHeight = sourceHeight;
            cropWidth = Math.max(1, Math.round(cropHeight * targetAspect));
        } else {
            cropWidth = sourceWidth;
            cropHeight = Math.max(1, Math.round(cropWidth / targetAspect));
        }

        Bitmap cropped = (cropWidth == sourceWidth && cropHeight == sourceHeight)
            ? source
            : Bitmap.createBitmap(source, (sourceWidth - cropWidth) / 2, (sourceHeight - cropHeight) / 2, cropWidth, cropHeight);

        long pixels = (long) cropped.getWidth() * (long) cropped.getHeight();
        float scale = 1f;
        if (pixels > MAX_DECODED_PIXELS) {
            scale = (float) Math.sqrt((double) MAX_DECODED_PIXELS / (double) pixels);
        }

        if (scale >= 1f) return cropped;

        int scaledWidth = Math.max(1, Math.round(cropped.getWidth() * scale));
        int scaledHeight = Math.max(1, Math.round(cropped.getHeight() * scale));
        Bitmap scaled = Bitmap.createScaledBitmap(cropped, scaledWidth, scaledHeight, true);
        if (scaled != cropped) cropped.recycle();
        return scaled;
    }

    /** Calculate a power of two {@code inSampleSize} that keeps the decoded image at least as big as the view. */
    private static int calculateInSampleSize(int inWidth, int inHeight, int reqWidth, int reqHeight) {
        int inSampleSize = 1;
        if (reqWidth <= 0 || reqHeight <= 0) return inSampleSize;
        while ((inWidth / (inSampleSize * 2)) >= reqWidth && (inHeight / (inSampleSize * 2)) >= reqHeight) {
            inSampleSize *= 2;
        }
        return inSampleSize;
    }

    private static void recycleCachedBitmap() {
        if (mCachedBitmap != null) {
            if (!mCachedBitmap.isRecycled()) mCachedBitmap.recycle();
            mCachedBitmap = null;
        }
        mCachedPath = null;
        mCachedLastModified = 0;
        mCachedWidth = 0;
        mCachedHeight = 0;
    }

}
