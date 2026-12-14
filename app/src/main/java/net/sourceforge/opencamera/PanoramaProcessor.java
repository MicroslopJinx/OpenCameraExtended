package net.sourceforge.opencamera;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Point;
//import android.graphics.PorterDuff;
//import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.os.Build;
import android.os.Environment;
import android.os.SharedMemory;
import android.util.Log;

public class PanoramaProcessor {
    private static final String TAG = "PanoramaProcessor";

    private final MainActivity main_activity;
    private final HDRProcessor hdrProcessor;

    public PanoramaProcessor(MainActivity main_activity, HDRProcessor hdrProcessor) {
        this.main_activity = main_activity;
        this.hdrProcessor = hdrProcessor;
    }

    public void onDestroy() {
        if( MyDebug.LOG )
            Log.d(TAG, "onDestroy");
    }

    private Bitmap reduceBitmap(Bitmap bitmap) {
        if( MyDebug.LOG )
            Log.d(TAG, "reduceBitmap");
        long time_s = 0;
        if( MyDebug.LOG )
            time_s = System.currentTimeMillis();

        int width = bitmap.getWidth();
        int height = bitmap.getHeight();

        Bitmap reduced_bitmap = Bitmap.createBitmap(width/2, height/2, Bitmap.Config.ARGB_8888);

        //final boolean use_reduce_2d = true;
        final boolean use_reduce_2d = false; // faster to do reduce as two 1D passes (note this gives minor differences in resultant images due to numerical wobble)
        if( use_reduce_2d ) {
            JavaImageFunctionsPanorama.ReduceBitmapFunction function = new JavaImageFunctionsPanorama.ReduceBitmapFunction(bitmap);
            JavaImageProcessing.applyFunction(function, null, reduced_bitmap, 0, 0, reduced_bitmap.getWidth(), reduced_bitmap.getHeight());
        }
        else {

            /*
            // work on bitmap directly:

            Bitmap reduced_bitmap_x = Bitmap.createBitmap(width/2, height, Bitmap.Config.ARGB_8888);
            JavaImageFunctionsPanorama.ReduceBitmapXFunction function_x = new JavaImageFunctionsPanorama.ReduceBitmapXFunction(bitmap);
            JavaImageProcessing.applyFunction(function_x, null, reduced_bitmap_x, 0, 0, reduced_bitmap_x.getWidth(), reduced_bitmap_x.getHeight());
            if( MyDebug.LOG )
                Log.d(TAG, "### time for reduceBitmapX: " + (System.currentTimeMillis() - time_s));

            JavaImageFunctionsPanorama.ReduceBitmapYFunction function_y = new JavaImageFunctionsPanorama.ReduceBitmapYFunction(reduced_bitmap_x);
            JavaImageProcessing.applyFunction(function_y, null, reduced_bitmap, 0, 0, reduced_bitmap.getWidth(), reduced_bitmap.getHeight());

            reduced_bitmap_x.recycle();
            */

            // work with temp arrays instead of bitmaps
            byte [] bitmap_argb;
            {
                int [] pixels = new int[width*height];
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
                if( MyDebug.LOG )
                    Log.d(TAG, "### reduceBitmap: time after getPixels: " + (System.currentTimeMillis() - time_s));
                // convert int[] array to byte[] array
                ByteBuffer byte_buffer = ByteBuffer.allocate(4*width*height);
                IntBuffer int_buffer = byte_buffer.asIntBuffer();
                int_buffer.put(pixels);
                bitmap_argb = byte_buffer.array();
                if( MyDebug.LOG )
                    Log.d(TAG, "### reduceBitmap: time after converting int array to byte array: " + (System.currentTimeMillis() - time_s));
            }

            byte [] reduced_bitmap_x_argb = new byte[4*(width/2)*(height)];
            JavaImageFunctionsPanorama.ReduceBitmapXFullFunction function_x = new JavaImageFunctionsPanorama.ReduceBitmapXFullFunction(bitmap_argb, reduced_bitmap_x_argb, width/2);
            JavaImageProcessing.applyFunction(function_x, null, null, 0, 0, width/2,  height);
            if( MyDebug.LOG )
                Log.d(TAG, "### time for reduceBitmapX: " + (System.currentTimeMillis() - time_s));

            // noinspection UnusedAssignment
            bitmap_argb = null; // help garbage collection

            byte [] reduced_bitmap_argb = new byte[4*(width/2)*(height/2)];
            JavaImageFunctionsPanorama.ReduceBitmapYFullFunction function_y = new JavaImageFunctionsPanorama.ReduceBitmapYFullFunction(reduced_bitmap_x_argb, reduced_bitmap_argb, width/2, height/2);
            JavaImageProcessing.applyFunction(function_y, null, null, 0, 0, width/2,  height/2);
            if( MyDebug.LOG )
                Log.d(TAG, "### time for reduceBitmapY: " + (System.currentTimeMillis() - time_s));

            // noinspection UnusedAssignment
            reduced_bitmap_x_argb = null; // help garbage collection

            {
                int [] pixels = new int[(width/2)*(height/2)];
                IntBuffer int_buffer = ByteBuffer.wrap(reduced_bitmap_argb).asIntBuffer();
                int_buffer.get(pixels);
                if( MyDebug.LOG )
                    Log.d(TAG, "### reduceBitmap: time after converting byte array to int array: " + (System.currentTimeMillis() - time_s));
                reduced_bitmap.setPixels(pixels,0, width/2, 0, 0, width/2, height/2);
                if( MyDebug.LOG )
                    Log.d(TAG, "### reduceBitmap: time after setPixels: " + (System.currentTimeMillis() - time_s));
            }
        }
        if( MyDebug.LOG )
            Log.d(TAG, "### time for reduceBitmap: " + (System.currentTimeMillis() - time_s));

        return reduced_bitmap;
    }

    private Bitmap expandBitmap(Bitmap bitmap) {
        if( MyDebug.LOG )
            Log.d(TAG, "expandBitmap");
        long time_s = 0;
        if( MyDebug.LOG )
            time_s = System.currentTimeMillis();

        int width = bitmap.getWidth();
        int height = bitmap.getHeight();

        /*
        // work on bitmap directly:

        Bitmap expanded_bitmap = Bitmap.createBitmap(2*width, 2*height, Bitmap.Config.ARGB_8888);
        if( MyDebug.LOG )
            Log.d(TAG, "### expandBitmap: time after create expanded_bitmap: " + (System.currentTimeMillis() - time_s));
        JavaImageFunctionsPanorama.ExpandBitmapFunction function = new JavaImageFunctionsPanorama.ExpandBitmapFunction(bitmap);
        JavaImageProcessing.applyFunction(function, null, expanded_bitmap, 0, 0, expanded_bitmap.getWidth(), expanded_bitmap.getHeight());
        if( MyDebug.LOG )
            Log.d(TAG, "### expandBitmap: time after expand: " + (System.currentTimeMillis() - time_s));

        Bitmap temp_bitmap = Bitmap.createBitmap(2*width, 2*height, Bitmap.Config.ARGB_8888);
        if( MyDebug.LOG )
            Log.d(TAG, "### expandBitmap: time after create temp_bitmap: " + (System.currentTimeMillis() - time_s));
        JavaImageFunctionsPanorama.Blur1dXFunction function_blur1dX = new JavaImageFunctionsPanorama.Blur1dXFunction(expanded_bitmap);
        JavaImageProcessing.applyFunction(function_blur1dX, null, temp_bitmap, 0, 0, temp_bitmap.getWidth(), temp_bitmap.getHeight());
        if( MyDebug.LOG )
            Log.d(TAG, "### expandBitmap: time after blur1dX: " + (System.currentTimeMillis() - time_s));

        // now re-use expanded_bitmap for the result_bitmap
        @SuppressWarnings("UnnecessaryLocalVariable")
        Bitmap result_bitmap = expanded_bitmap;
        JavaImageFunctionsPanorama.Blur1dYFunction function_blur1dY = new JavaImageFunctionsPanorama.Blur1dYFunction(temp_bitmap);
        JavaImageProcessing.applyFunction(function_blur1dY, null, result_bitmap, 0, 0, result_bitmap.getWidth(), result_bitmap.getHeight());
        if( MyDebug.LOG )
            Log.d(TAG, "### expandBitmap: time after blur1dY: " + (System.currentTimeMillis() - time_s));

        temp_bitmap.recycle();
        */

        // work with temp arrays instead of bitmaps

        byte [] bitmap_argb;
        {
            int [] pixels = new int[width*height];
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
            if( MyDebug.LOG )
                Log.d(TAG, "### expandBitmap: time after getPixels: " + (System.currentTimeMillis() - time_s));
            /*bitmap_argb = new byte[4*width*height];
            for(int byte_i=0,int_i=0;int_i<width*height;byte_i+=4,int_i++) {
                int color = pixels[int_i];
                bitmap_argb[byte_i] = (byte)((color >> 24) & 0xFF);
                bitmap_argb[byte_i+1] = (byte)((color >> 16) & 0xFF);
                bitmap_argb[byte_i+2] = (byte)((color >> 8) & 0xFF);
                bitmap_argb[byte_i+3] = (byte)(color & 0xFF);
            }*/
            // convert int[] array to byte[] array
            ByteBuffer byte_buffer = ByteBuffer.allocate(4*width*height);
            IntBuffer int_buffer = byte_buffer.asIntBuffer();
            int_buffer.put(pixels);
            bitmap_argb = byte_buffer.array();
            if( MyDebug.LOG )
                Log.d(TAG, "### expandBitmap: time after converting int array to byte array: " + (System.currentTimeMillis() - time_s));
        }

        byte [] expanded_bitmap_argb = new byte[4*(2*width)*(2*height)];
        JavaImageFunctionsPanorama.ExpandBitmapFullFunction function = new JavaImageFunctionsPanorama.ExpandBitmapFullFunction(bitmap_argb, expanded_bitmap_argb, 2*width, 2*height);
        JavaImageProcessing.applyFunction(function, null, null, 0, 0, 2*width, 2*height);
        if( MyDebug.LOG )
            Log.d(TAG, "### expandBitmap: time after expand: " + (System.currentTimeMillis() - time_s));

        // noinspection UnusedAssignment
        bitmap_argb = null; // help garbage collection

        /*Bitmap expanded_bitmap = Bitmap.createBitmap(2*width, 2*height, Bitmap.Config.ARGB_8888);
        if( MyDebug.LOG )
            Log.d(TAG, "### expandBitmap: time after create expanded_bitmap: " + (System.currentTimeMillis() - time_s));
        JavaImageFunctionsPanorama.ExpandBitmapFunction function = new JavaImageFunctionsPanorama.ExpandBitmapFunction(bitmap);
        JavaImageProcessing.applyFunction(function, null, expanded_bitmap, 0, 0, expanded_bitmap.getWidth(), expanded_bitmap.getHeight());
        if( MyDebug.LOG )
            Log.d(TAG, "### expandBitmap: time after expand: " + (System.currentTimeMillis() - time_s));

        byte [] expanded_bitmap_argb = new byte[4*(2*width)*(2*height)];
        {
            int [] pixels = new int[(2*width)*(2*height)];
            expanded_bitmap.getPixels(pixels, 0, 2*width, 0, 0, 2*width, 2*height);
            for(int byte_i=0,int_i=0;int_i<(2*width)*(2*height);byte_i+=4,int_i++) {
                int color = pixels[int_i];
                expanded_bitmap_argb[byte_i] = (byte)((color >> 24) & 0xFF);
                expanded_bitmap_argb[byte_i+1] = (byte)((color >> 16) & 0xFF);
                expanded_bitmap_argb[byte_i+2] = (byte)((color >> 8) & 0xFF);
                expanded_bitmap_argb[byte_i+3] = (byte)(color & 0xFF);
            }
            expanded_bitmap.recycle();
        }*/

        byte [] temp_bitmap_argb = new byte[4*(2*width)*(2*height)];
        JavaImageFunctionsPanorama.Blur1dXFullFunction function_blur1dX = new JavaImageFunctionsPanorama.Blur1dXFullFunction(expanded_bitmap_argb, temp_bitmap_argb, 2*width, 2*height);
        JavaImageProcessing.applyFunction(function_blur1dX, null, null, 0, 0, 2*width, 2*height);
        if( MyDebug.LOG )
            Log.d(TAG, "### expandBitmap: time after blur1dX: " + (System.currentTimeMillis() - time_s));

        /*Bitmap temp_bitmap = Bitmap.createBitmap(2*width, 2*height, Bitmap.Config.ARGB_8888);
        if( MyDebug.LOG )
            Log.d(TAG, "### expandBitmap: time after create temp_bitmap: " + (System.currentTimeMillis() - time_s));
        JavaImageFunctionsPanorama.Blur1dXFunction function_blur1dX = new JavaImageFunctionsPanorama.Blur1dXFunction(expanded_bitmap);
        JavaImageProcessing.applyFunction(function_blur1dX, null, temp_bitmap, 0, 0, temp_bitmap.getWidth(), temp_bitmap.getHeight());
        if( MyDebug.LOG )
            Log.d(TAG, "### expandBitmap: time after blur1dX: " + (System.currentTimeMillis() - time_s));
        expanded_bitmap.recycle();

        byte [] temp_bitmap_argb = new byte[4*(2*width)*(2*height)];
        {
            int [] pixels = new int[(2*width)*(2*height)];
            temp_bitmap.getPixels(pixels, 0, 2*width, 0, 0, 2*width, 2*height);
            for(int byte_i=0,int_i=0;int_i<(2*width)*(2*height);byte_i+=4,int_i++) {
                int color = pixels[int_i];
                temp_bitmap_argb[byte_i] = (byte)((color >> 24) & 0xFF);
                temp_bitmap_argb[byte_i+1] = (byte)((color >> 16) & 0xFF);
                temp_bitmap_argb[byte_i+2] = (byte)((color >> 8) & 0xFF);
                temp_bitmap_argb[byte_i+3] = (byte)(color & 0xFF);
            }
            temp_bitmap.recycle();
        }*/

        //byte [] result_bitmap_argb = new byte[4*(2*width)*(2*height)];
        // now re-use expanded_bitmap for the result_bitmap
        @SuppressWarnings("UnnecessaryLocalVariable")
        byte [] result_bitmap_argb = expanded_bitmap_argb;

        JavaImageFunctionsPanorama.Blur1dYFullFunction function_blur1dY = new JavaImageFunctionsPanorama.Blur1dYFullFunction(temp_bitmap_argb, result_bitmap_argb, 2*width, 2*height);
        JavaImageProcessing.applyFunction(function_blur1dY, null, null, 0, 0, 2*width, 2*height);
        if( MyDebug.LOG )
            Log.d(TAG, "### expandBitmap: time after blur1dY: " + (System.currentTimeMillis() - time_s));

        // noinspection UnusedAssignment
        temp_bitmap_argb = null; // help garbage collection

        Bitmap result_bitmap = Bitmap.createBitmap(2*width, 2*height, Bitmap.Config.ARGB_8888);
        {
            int [] pixels = new int[(2*width)*(2*height)];
            /*for(int byte_i=0,int_i=0;int_i<(2*width)*(2*height);byte_i+=4,int_i++) {
                int a = result_bitmap_argb[byte_i] & 0xFF;
                int r = result_bitmap_argb[byte_i+1] & 0xFF;
                int g = result_bitmap_argb[byte_i+2] & 0xFF;
                int b = result_bitmap_argb[byte_i+3] & 0xFF;
                pixels[int_i] = (a << 24) | (r << 16) | (g << 8) | b;
            }*/
            IntBuffer int_buffer = ByteBuffer.wrap(result_bitmap_argb).asIntBuffer();
            int_buffer.get(pixels);
            if( MyDebug.LOG )
                Log.d(TAG, "### expandBitmap: time after converting byte array to int array: " + (System.currentTimeMillis() - time_s));
            result_bitmap.setPixels(pixels,0, 2*width, 0, 0, 2*width, 2*height);
            if( MyDebug.LOG )
                Log.d(TAG, "### expandBitmap: time after setPixels: " + (System.currentTimeMillis() - time_s));
        }

        return result_bitmap;
    }

    /** Creates a floating point array representing a bitmap where each pixel equals the pixel from
     *  bitmap0 minus the corresponding pixel from bitmap1.
     */
    private float [] subtractBitmap(Bitmap bitmap0, Bitmap bitmap1) {
        if( MyDebug.LOG )
            Log.d(TAG, "subtractBitmap");
        int width = bitmap0.getWidth();
        int height = bitmap0.getHeight();
        if( bitmap1.getWidth() != width || bitmap1.getHeight() != height ) {
            Log.e(TAG, "bitmaps of different dimensions");
            throw new RuntimeException();
        }
        float [] result_rgbf = new float[3*width*height];

        JavaImageFunctionsPanorama.SubtractBitmapFunction function = new JavaImageFunctionsPanorama.SubtractBitmapFunction(result_rgbf, bitmap1);
        JavaImageProcessing.applyFunction(function, bitmap0, null, 0, 0, bitmap0.getWidth(), bitmap0.getHeight());

        return result_rgbf;
    }

    /** Updates bitmap0 such that each pixel equals the pixel from bitmap0 plus the
     *  corresponding pixel from bitmap1.
     *  bitmap0 should be of type RGBA_8888, bitmap1 should be of type RGBf.
     */
    private void addBitmap(Bitmap bitmap0, float [] bitmap1) {
        if( MyDebug.LOG )
            Log.d(TAG, "addBitmap");
        int width = bitmap0.getWidth();
        int height = bitmap0.getHeight();
        if( bitmap1.length != 3*width*height ) {
            Log.e(TAG, "bitmaps of different dimensions");
            throw new RuntimeException();
        }
        JavaImageFunctionsPanorama.AddBitmapFunction function = new JavaImageFunctionsPanorama.AddBitmapFunction(bitmap1, width);
        JavaImageProcessing.applyFunction(function, bitmap0, bitmap0, 0, 0, bitmap0.getWidth(), bitmap0.getHeight());
    }

    private List<Bitmap> createGaussianPyramid(Bitmap bitmap, int n_levels) {
        if( MyDebug.LOG )
            Log.d(TAG, "createGaussianPyramid");
        List<Bitmap> pyramid = new ArrayList<>();

        pyramid.add(bitmap);
        for(int i=0;i<n_levels;i++ ) {
            bitmap = reduceBitmap(bitmap);
            pyramid.add(bitmap);
        }

        return pyramid;
    }

    private static class LaplacianPyramid {
        private final List<float []> diffs; // floating point diffs, i-th entry equal to [G(i) - G'(i+1)], where G(i) is the i-th level of the gaussian pyramid
        private final List<Integer> widths; // width of each floating point bitmap in diffs
        private final List<Integer> heights; // width of each floating point bitmap in diffs
        private Bitmap top_level;

        LaplacianPyramid() {
            this.diffs = new ArrayList<>();
            this.widths = new ArrayList<>();
            this.heights = new ArrayList<>();
        }

        void addDiff(float [] diff, int width, int height) {
            this.diffs.add(diff);
            this.widths.add(width);
            this.heights.add(height);
        }

        void setTopLevel(Bitmap top_level) {
            this.top_level = top_level;
        }
    }

    /** Creates a laplacian pyramid of the supplied bitmap, ordered from bottom to top. The i-th
     *  entry of the diffs array is equal to [G(i) - G'(i+1)], where G(i) is the i-th level of the gaussian pyramid,
     *  and G' is created by expanding a level of the gaussian pyramid. The last
     *  (i.e., top) level of the gaussian pyramid is stored as top_level.
     *  The diffs are of type floating point (RGB); the top_level is of type
     *  RGBA_8888.
     */
    private LaplacianPyramid createLaplacianPyramid(Bitmap bitmap, int n_levels, String name) {
        if( MyDebug.LOG )
            Log.d(TAG, "createLaplacianPyramid");
        long time_s = 0;
        if( MyDebug.LOG )
            time_s = System.currentTimeMillis();

        List<Bitmap> gaussianPyramid = createGaussianPyramid(bitmap, n_levels);
        if( MyDebug.LOG )
            Log.d(TAG, "### createLaplacianPyramid: time after createGaussianPyramid: " + (System.currentTimeMillis() - time_s));
        /*if( MyDebug.LOG )
        {
            // debug
            savePyramid("gaussian", gaussianPyramid);
        }*/

        LaplacianPyramid pyramid = new LaplacianPyramid();

        for(int i=0;i<gaussianPyramid.size()-1;i++) {
            if( MyDebug.LOG )
                Log.d(TAG, "createLaplacianPyramid: i = " + i);
            Bitmap this_gauss = gaussianPyramid.get(i);
            Bitmap next_gauss = gaussianPyramid.get(i+1);
            Bitmap next_gauss_expanded = expandBitmap(next_gauss);

            if( MyDebug.LOG )
                Log.d(TAG, "### createLaplacianPyramid: time after expandBitmap for level " + i + ": " + (System.currentTimeMillis() - time_s));
            float [] difference_rgbf = subtractBitmap(this_gauss, next_gauss_expanded);
            pyramid.addDiff(difference_rgbf, this_gauss.getWidth(), this_gauss.getHeight());
            if( MyDebug.LOG )
                Log.d(TAG, "### createLaplacianPyramid: time after subtractBitmap for level " + i + ": " + (System.currentTimeMillis() - time_s));

            /*this_gauss_rs.destroy();
            gaussianPyramid_rs.set(i, null); // to help garbage collection*/
            this_gauss.recycle();
            gaussianPyramid.set(i, null); // to help garbage collection
            next_gauss_expanded.recycle();
            //next_gauss_expanded_rs.destroy();
            if( MyDebug.LOG )
                Log.d(TAG, "### createLaplacianPyramid: time after level " + i + ": " + (System.currentTimeMillis() - time_s));
        }
        //pyramid.add(gaussianPyramid_rs.get(gaussianPyramid.size()-1));
        pyramid.setTopLevel(gaussianPyramid.get(gaussianPyramid.size()-1));

        return pyramid;
    }

    private Bitmap collapseLaplacianPyramid(LaplacianPyramid pyramid) {
        if( MyDebug.LOG )
            Log.d(TAG, "collapseLaplacianPyramid");

        Bitmap bitmap = pyramid.top_level;
        for(int i=pyramid.diffs.size()-1;i>=0;i--) {
            Bitmap expanded_bitmap = expandBitmap(bitmap);
            bitmap.recycle();
            addBitmap(expanded_bitmap, pyramid.diffs.get(i));
            bitmap = expanded_bitmap;
        }

        return bitmap;
    }

    private void computeInterpolatedBestPath(int [] interpolated_best_path, int width, int height, int blend_width, int [] best_path, int best_path_n_x) {
        float best_path_y_scale = best_path.length/(float)height;
        for(int y=0;y<height;y++) {
            if( false )
            {
                // no interpolation:
                int best_path_y_index = (int)((y+0.5f)*best_path_y_scale);
                int best_path_value = best_path[best_path_y_index];
                //interpolated_best_path[y] = (int)((best_path_value+1) * best_path_x_width + 0.5f);
                float alpha = best_path_value / (best_path_n_x-1.0f);
                float frac = (1.0f - alpha) * 0.25f + alpha * 0.75f;
                interpolated_best_path[y] = (int)(frac*width + 0.5f);
                    /*if( MyDebug.LOG ) {
                        Log.d(TAG, "    interpolated_best_path[" + y + "]: " + interpolated_best_path[y] + " (best_path_value " + best_path_value + ")");
                    }*/
            }
            //if( false )
            {
                // linear interpolation
                float best_path_y_index = ((y+0.5f)*best_path_y_scale);
                float best_path_value;
                if( best_path_y_index <= 0.5f ) {
                    best_path_value = best_path[0];
                }
                else if( best_path_y_index >= best_path.length-1+0.5f ) {
                    best_path_value = best_path[best_path.length-1];
                }
                else {
                    best_path_y_index -= 0.5f;
                    int best_path_y_index_i = (int)best_path_y_index;
                    float linear_alpha = best_path_y_index - best_path_y_index_i;
                    //float alpha = linear_alpha;
                    //final float edge_length = 0.25f;
                    final float edge_length = 0.1f;
                    float alpha;
                    if( linear_alpha < edge_length )
                        alpha = 0.0f;
                    else if( linear_alpha > 1.0f-edge_length )
                        alpha = 1.0f;
                    else
                        alpha = (linear_alpha - edge_length) / (1.0f - 2.0f*edge_length);
                    int prev_best_path = best_path[best_path_y_index_i];
                    int next_best_path = best_path[best_path_y_index_i+1];
                    best_path_value = (1.0f-alpha) * prev_best_path + alpha * next_best_path;
                        /*if( MyDebug.LOG ) {
                            Log.d(TAG, "    alpha: " + alpha);
                            Log.d(TAG, "    prev_best_path: " + prev_best_path);
                            Log.d(TAG, "    next_best_path: " + next_best_path);
                        }*/
                }
                //interpolated_best_path[y] = (int)((best_path_value+1) * best_path_x_width + 0.5f);
                float alpha = best_path_value / (best_path_n_x-1.0f);
                float frac = (1.0f - alpha) * 0.25f + alpha * 0.75f;
                interpolated_best_path[y] = (int)(frac*width + 0.5f);
                    /*if( MyDebug.LOG ) {
                        Log.d(TAG, "    interpolated_best_path[" + y + "]: " + interpolated_best_path[y] + " (best_path_value " + best_path_value + ")");
                    }*/
            }
            if( interpolated_best_path[y] - blend_width/2 < 0 ) {
                Log.e(TAG, "    interpolated_best_path[" + y + "]: " + interpolated_best_path[y]);
                Log.e(TAG, "    blend_width: " + blend_width);
                Log.e(TAG, "    width: " + width);
                throw new RuntimeException("blend window runs off left hand size");
            }
            else if( interpolated_best_path[y] + blend_width/2 > width ) {
                Log.e(TAG, "    interpolated_best_path[" + y + "]: " + interpolated_best_path[y]);
                Log.e(TAG, "    blend_width: " + blend_width);
                Log.e(TAG, "    width: " + width);
                throw new RuntimeException("blend window runs off right hand size");
            }
        }
    }

    /** Updates every entry in pyramid0 to be a blend from the left hand of pyramid0 to the
     *  right hand of pyramid1.
     *  Note that the width of the blend region will be half of the width of each image.
     * @param best_path If non-null, the blend region will follow the supplied best path.
     */
    private void mergePyramids(LaplacianPyramid pyramid0, LaplacianPyramid pyramid1, int [] best_path, int best_path_n_x) {
        if( MyDebug.LOG )
            Log.d(TAG, "mergePyramids");

        if( best_path == null ) {
            best_path = new int[1];
            best_path_n_x = 3;
            best_path[0] = 1;
            //best_path[0] = 2; // test
        }
        if( MyDebug.LOG ) {
            for(int i=0;i<best_path.length;i++)
                Log.d(TAG, "best_path[" + i + "]: " + best_path[i]);
        }

        int max_height = 0;
        for(int i=0;i<pyramid0.heights.size();i++) {
            int height = pyramid0.heights.get(i);
            max_height = Math.max(max_height, height);
        }
        {
            int height = pyramid0.top_level.getHeight();
            max_height = Math.max(max_height, height);
        }

        int [] interpolated_best_path = new int[max_height];

        for(int i=0;i<pyramid0.diffs.size();i++) {
            int width = pyramid0.widths.get(i);
            int height = pyramid0.heights.get(i);
            if( pyramid1.widths.get(i) != width || pyramid1.heights.get(i) != height ) {
                Log.e(TAG, "pyramids of different dimensions");
                throw new RuntimeException();
            }

            // when using best_path, we have a narrower region to blend across
            int blend_window_width = width/2;
            int blend_width;
            {
                blend_width = 2;
                for(int j=0;j<i;j++) {
                    blend_width *= 2;
                }
                blend_width = Math.min(blend_width, blend_window_width);
            }

            // compute interpolated_best_path
            computeInterpolatedBestPath(interpolated_best_path, width, height, blend_width, best_path, best_path_n_x);

            JavaImageFunctionsPanorama.MergefFunction function = new JavaImageFunctionsPanorama.MergefFunction(pyramid0.diffs.get(i), pyramid1.diffs.get(i), blend_width, width, interpolated_best_path);
            JavaImageProcessing.applyFunction(function, null, null, 0, 0, width, height);
        }
        // now do top_level
        {
            int width = pyramid0.top_level.getWidth();
            int height = pyramid0.top_level.getHeight();
            if( pyramid1.top_level.getWidth() != width || pyramid1.top_level.getHeight() != height ) {
                Log.e(TAG, "pyramids of different dimensions");
                throw new RuntimeException();
            }

            // when using best_path, we have a narrower region to blend across
            @SuppressWarnings("UnnecessaryLocalVariable")
            int blend_window_width = width/2;
            @SuppressWarnings("UnnecessaryLocalVariable")
            int blend_width = blend_window_width;

            // compute interpolated_best_path
            computeInterpolatedBestPath(interpolated_best_path, width, height, blend_width, best_path, best_path_n_x);

            JavaImageFunctionsPanorama.MergeFunction function = new JavaImageFunctionsPanorama.MergeFunction(pyramid1.top_level, blend_width, interpolated_best_path);
            JavaImageProcessing.applyFunction(function, pyramid0.top_level, pyramid0.top_level, 0, 0, width, height);
        }
    }

    /** For testing.
     */
    private void saveBitmap(Bitmap bitmap, String name) {
        try {
            File file = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM) + "/" + name);
            OutputStream outputStream = new FileOutputStream(file);
            if( name.toLowerCase().endsWith(".png") )
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream);
            else
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, outputStream);
            outputStream.close();
            main_activity.getStorageUtils().broadcastFile(file, true, false, true, false, null);
        }
        catch(IOException e) {
            MyDebug.logStackTrace(TAG, "failed to save file", e);
            throw new RuntimeException();
        }
    }

    private final static int blend_n_levels = 4; // number of levels used for pyramid blending

    /** Bitmaps passed to blendPyramids must have width and height each a multiple of the value
     *  returned by this function.
     */
    private static int getBlendDimension() {
        return (int)(Math.pow(2.0, blend_n_levels)+0.5);
    }

    /** Returns a bitmap that blends between lhs and rhs, using Laplacian pyramid blending.
     *  Note that the width of the blend region will be half of the width of the image. The blend
     *  region will follow a path in order to minimise the transition between the images.
     */
    private Bitmap blendPyramids(Bitmap lhs, Bitmap rhs) {
        long time_s = 0;
        if( MyDebug.LOG )
            time_s = System.currentTimeMillis();

        // debug
        /*if( MyDebug.LOG )
        {
            saveBitmap(lhs, "lhs.jpg");
            saveBitmap(rhs, "rhs.jpg");
        }*/

        if( lhs.getWidth() != rhs.getWidth() || lhs.getHeight() != rhs.getHeight() ) {
            Log.e(TAG, "lhs/rhs bitmaps of different dimensions");
            throw new RuntimeException();
        }

        final int blend_dimension = getBlendDimension();
        if( lhs.getWidth() % blend_dimension != 0 ) {
            Log.e(TAG, "bitmap width " + lhs.getWidth() + " not a multiple of " + blend_dimension);
            throw new RuntimeException();
        }
        else if( lhs.getHeight() % blend_dimension != 0 ) {
            Log.e(TAG, "bitmap height " + lhs.getHeight() + " not a multiple of " + blend_dimension);
            throw new RuntimeException();
        }

        //final boolean find_best_path = false;
        final boolean find_best_path = true;
        //final int best_path_n_x = 3;
        final int best_path_n_x = 7;
        final int best_path_n_y = 8;
        //final int best_path_n_y = 16;
        int [] best_path = null;
        if( find_best_path ) {
            best_path = new int[best_path_n_y];

            //Bitmap best_path_lhs = lhs;
            //Bitmap best_path_rhs = rhs;
            final int scale_factor = 4;
            Bitmap best_path_lhs = Bitmap.createScaledBitmap(lhs, lhs.getWidth()/scale_factor, lhs.getHeight()/scale_factor, true);
            Bitmap best_path_rhs = Bitmap.createScaledBitmap(rhs, rhs.getWidth()/scale_factor, rhs.getHeight()/scale_factor, true);
            // debug
            /*if( MyDebug.LOG )
            {
                saveBitmap(best_path_lhs, "best_path_lhs.jpg");
                saveBitmap(best_path_rhs, "best_path_rhs.jpg");
            }*/

            JavaImageFunctionsPanorama.PyramidBlendingComputeErrorFunction compute_error_function = new JavaImageFunctionsPanorama.PyramidBlendingComputeErrorFunction(best_path_rhs);

            int window_width = Math.max(2, best_path_lhs.getWidth()/8);
            int start_y = 0, stop_y;
            for(int y=0;y<best_path_n_y;y++) {
                best_path[y] = -1;
                int best_error = -1;

                stop_y = ((y+1) * best_path_lhs.getHeight()) / best_path_n_y;

                //int start_x = 0, stop_x;
                for(int x=0;x<best_path_n_x;x++) {
                    // windows for computing best path should be centred with the path centres we'll actually take
                    float alpha = ((float)x)/(best_path_n_x-1.0f);
                    float frac = (1.0f - alpha) * 0.25f + alpha * 0.75f;
                    int mid_x = (int)(frac * best_path_lhs.getWidth() + 0.5f);
                    int start_x = mid_x - window_width/2;
                    int stop_x = mid_x + window_width/2;
                    //stop_x = ((x+1) * best_path_lhs.getWidth()) / best_path_n_x;

                    JavaImageProcessing.applyFunction(compute_error_function, best_path_lhs, null, start_x, start_y, stop_x, stop_y);
                    int this_error = compute_error_function.getError();
                    //start_x = stop_x; // set for next iteration

                    if( MyDebug.LOG )
                        Log.d(TAG, "    best_path error[" + x + "][" + y + "]: " + this_error);
                    if( best_path[y] == -1 || this_error < best_error ) {
                        best_path[y] = x;
                        best_error = this_error;
                    }
                }

                start_y = stop_y; // set for next iteration

                //best_path[y] = 1; // test
                //best_path[y] = y % best_path_n_x; // test
                if( MyDebug.LOG )
                    Log.d(TAG, "best_path [" + y + "]: " + best_path[y]);
            }

            if( best_path_lhs != lhs ) {
                best_path_lhs.recycle();
            }
            if( best_path_rhs != rhs ) {
                best_path_rhs.recycle();
            }

            if( MyDebug.LOG )
                Log.d(TAG, "### blendPyramids: time after finding best path: " + (System.currentTimeMillis() - time_s));
        }

        Bitmap merged_bitmap;
        {
            LaplacianPyramid lhs_pyramid = createLaplacianPyramid(lhs, blend_n_levels, "lhs");
            if( MyDebug.LOG )
                Log.d(TAG, "### blendPyramids: time after createLaplacianPyramid 1st call: " + (System.currentTimeMillis() - time_s));
            LaplacianPyramid rhs_pyramid = createLaplacianPyramid(rhs, blend_n_levels, "rhs");
            if( MyDebug.LOG )
                Log.d(TAG, "### blendPyramids: time after createLaplacianPyramid 2nd call: " + (System.currentTimeMillis() - time_s));


            mergePyramids(lhs_pyramid, rhs_pyramid, best_path, best_path_n_x);
            if( MyDebug.LOG )
                Log.d(TAG, "### blendPyramids: time after mergePyramids: " + (System.currentTimeMillis() - time_s));

            merged_bitmap = collapseLaplacianPyramid(lhs_pyramid);
            if( MyDebug.LOG )
                Log.d(TAG, "### blendPyramids: time after collapseLaplacianPyramid: " + (System.currentTimeMillis() - time_s));

            lhs_pyramid.top_level.recycle();
            rhs_pyramid.top_level.recycle();
        }

        // debug
        /*if( MyDebug.LOG )
        {
            savePyramid("merged_laplacian", lhs_pyramid);
            saveBitmap(merged_bitmap, "merged_bitmap.jpg");
        }*/

        if( MyDebug.LOG )
            Log.d(TAG, "### blendPyramids: time taken: " + (System.currentTimeMillis() - time_s));
        return merged_bitmap;
    }

    private static class FeatureMatch implements Comparable<FeatureMatch> {
        private final int index0, index1;
        private float distance; // from 0 to 1, higher means poorer match

        private FeatureMatch(int index0, int index1) {
            this.index0 = index0;
            this.index1 = index1;
        }

        @Override
        public int compareTo(FeatureMatch that) {
            //return (int)(this.distance - that.distance);
                /*if( this.distance > that.distance )
                    return 1;
                else if( this.distance < that.distance )
                    return -1;
                else
                    return 0;*/
            return Float.compare(this.distance, that.distance);
        }

        @Override
        public boolean equals(Object that) {
            return (that instanceof FeatureMatch) && compareTo((FeatureMatch)that) == 0;
        }
    }

    private static void computeDistancesBetweenMatches(List<FeatureMatch> matches, int st_indx, int nd_indx, int feature_descriptor_radius, List<Bitmap> bitmaps, int [] pixels0, int [] pixels1) {
        final int wid = 2*feature_descriptor_radius+1;
        final int wid2 = wid*wid;
        for(int indx=st_indx;indx<nd_indx;indx++) {
            FeatureMatch match = matches.get(indx);

                /*float distance = 0;
                for(int dy=-feature_descriptor_radius;dy<=feature_descriptor_radius;dy++) {
                    for(int dx=-feature_descriptor_radius;dx<=feature_descriptor_radius;dx++) {
                        int pixel0 = bitmaps.get(0).getPixel(point0.x + dx, point0.y + dy);
                        int pixel1 = bitmaps.get(1).getPixel(point1.x + dx, point1.y + dy);
                        //int value0 = (Color.red(pixel0) + Color.green(pixel0) + Color.blue(pixel0))/3;
                        //int value1 = (Color.red(pixel1) + Color.green(pixel1) + Color.blue(pixel1))/3;
                        int value0 = (int)(0.3*Color.red(pixel0) + 0.59*Color.green(pixel0) + 0.11*Color.blue(pixel0));
                        int value1 = (int)(0.3*Color.red(pixel1) + 0.59*Color.green(pixel1) + 0.11*Color.blue(pixel1));
                        int dist2 = value0*value0 + value1+value1;
                        distance += ((float)dist2)/65025.0f; // so distance for a given pixel is from 0 to 1
                    }
                }
                distance /= (float)wid2; // normalise from 0 to 1
                match.distance = distance;*/

            float fsum = 0, gsum = 0;
            float f2sum = 0, g2sum = 0;
            float fgsum = 0;

            // much faster to read via getPixels() rather than pixel by pixel
            //bitmaps.get(0).getPixels(pixels0, 0, wid, point0.x - feature_descriptor_radius, point0.y - feature_descriptor_radius, wid, wid);
            //bitmaps.get(1).getPixels(pixels1, 0, wid, point1.x - feature_descriptor_radius, point1.y - feature_descriptor_radius, wid, wid);
            //int pixel_idx = 0;

            int pixel_idx0 = match.index0*wid2;
            int pixel_idx1 = match.index1*wid2;

            for(int dy=-feature_descriptor_radius;dy<=feature_descriptor_radius;dy++) {
                for(int dx=-feature_descriptor_radius;dx<=feature_descriptor_radius;dx++) {
                    //int pixel0 = bitmaps.get(0).getPixel(point0.x + dx, point0.y + dy);
                    //int pixel1 = bitmaps.get(1).getPixel(point1.x + dx, point1.y + dy);

                    //int pixel0 = pixels0[pixel_idx];
                    //int pixel1 = pixels1[pixel_idx];
                    //pixel_idx++;

                    //int value0 = (Color.red(pixel0) + Color.green(pixel0) + Color.blue(pixel0))/3;
                    //int value1 = (Color.red(pixel1) + Color.green(pixel1) + Color.blue(pixel1))/3;
                    //int value0 = (int)(0.3*Color.red(pixel0) + 0.59*Color.green(pixel0) + 0.11*Color.blue(pixel0));
                    //int value1 = (int)(0.3*Color.red(pixel1) + 0.59*Color.green(pixel1) + 0.11*Color.blue(pixel1));

                    int value0 = pixels0[pixel_idx0];
                    int value1 = pixels1[pixel_idx1];
                    pixel_idx0++;
                    pixel_idx1++;

                    fsum += value0;
                    f2sum += value0*value0;
                    gsum += value1;
                    g2sum += value1*value1;
                    fgsum += value0*value1;
                }
            }
            float fden = wid2*f2sum - fsum*fsum;
            float f_recip = fden==0 ? 0.0f : 1/ fden;
            float gden = wid2*g2sum - gsum*gsum;
            float g_recip = gden==0 ? 0.0f : 1/ gden;
            float fg_corr = wid2*fgsum-fsum*gsum;
            //if( MyDebug.LOG ) {
            //  Log.d(TAG, "match distance: ");
            //  Log.d(TAG, "    fg_corr: " + fg_corr);
            //  Log.d(TAG, "    fden: " + fden);
            //  Log.d(TAG, "    gden: " + gden);
            //  Log.d(TAG, "    f_recip: " + f_recip);
            //  Log.d(TAG, "    g_recip: " + g_recip);
            //}
            // negate, as we want it so that lower value means better match, and normalise to 0-1
            match.distance = 1.0f-Math.abs((fg_corr*fg_corr*f_recip*g_recip));
        }
    }

    private static class ComputeDistancesBetweenMatchesThread extends Thread {
        private final List<FeatureMatch> matches;
        private final int st_indx;
        private final int nd_indx;
        private final int feature_descriptor_radius;
        private final List<Bitmap> bitmaps;
        private final int [] pixels0;
        private final int [] pixels1;

        ComputeDistancesBetweenMatchesThread(List<FeatureMatch> matches, int st_indx, int nd_indx, int feature_descriptor_radius, List<Bitmap> bitmaps, int [] pixels0, int [] pixels1) {
            super("ComputeDistancesBetweenMatchesThread");
            this.matches = matches;
            this.st_indx = st_indx;
            this.nd_indx = nd_indx;
            this.feature_descriptor_radius = feature_descriptor_radius;
            this.bitmaps = bitmaps;
            this.pixels0 = pixels0;
            this.pixels1 = pixels1;
        }

        public void run() {
            computeDistancesBetweenMatches(matches, st_indx, nd_indx, feature_descriptor_radius, bitmaps, pixels0, pixels1);
        }
    }

    static class AutoAlignmentByFeatureResult {
        final int offset_x;
        final int offset_y;
        final float rotation;
        final float y_scale;

        AutoAlignmentByFeatureResult(int offset_x, int offset_y, float rotation, float y_scale) {
            this.offset_x = offset_x;
            this.offset_y = offset_y;
            this.rotation = rotation;
            this.y_scale = y_scale;
        }
    }

    private AutoAlignmentByFeatureResult autoAlignmentByFeature(int width, int height, List<Bitmap> bitmaps, int debug_index) throws PanoramaProcessorException {
        if( MyDebug.LOG ) {
            Log.d(TAG, "autoAlignmentByFeature");
            Log.d(TAG, "width: " + width);
            Log.d(TAG, "height: " + height);
        }
        long time_s = 0;
        if( MyDebug.LOG )
            time_s = System.currentTimeMillis();
        if( bitmaps.size() != 2 ) {
            Log.e(TAG, "must have 2 bitmaps");
            throw new PanoramaProcessorException(PanoramaProcessorException.INVALID_N_IMAGES);
        }

        /*if( MyDebug.LOG )
            Log.d(TAG, "convert to greyscale");
        Bitmap [] gs_bitmaps = new Bitmap[bitmaps.size()];
        Paint paint = new Paint();
        ColorMatrix color_matrix = new ColorMatrix();
        color_matrix.set(new float[]{
                0.3f, 0.59f, 0.11f, 0.0f, 0.0f,
                0.0f, 0.0f, 0.0f, 0.0f, 0.0f,
                0.0f, 0.0f, 0.0f, 0.0f, 0.0f,
                0.0f, 0.0f, 0.0f, 0.0f, 0.0f
        });
        color_matrix.setSaturation(0);
        ColorMatrixColorFilter color_matrix_filter = new ColorMatrixColorFilter(color_matrix);
        paint.setColorFilter(color_matrix_filter);
        for(int i=0;i<bitmaps.size();i++) {
            gs_bitmaps[i] = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8);
            Canvas c = new Canvas(gs_bitmaps[i]);
            c.drawBitmap(gs_bitmaps[i], 0, 0, paint);
        }*/

        //final int feature_descriptor_radius = 2; // radius of square used to compare features
        final int feature_descriptor_radius = 3; // radius of square used to compare features
        //final int feature_descriptor_radius = 5; // radius of square used to compare features
        Point [][] points_arrays = new Point[2][];

        for(int i=0;i<bitmaps.size();i++) {
            if( MyDebug.LOG )
                Log.d(TAG, "detect features for image: " + i);

            float [] strength_rgbf;
            {
                if( MyDebug.LOG )
                    Log.d(TAG, "convert to greyscale");
                Bitmap gs_bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8);
                JavaImageFunctionsPanorama.ConvertToGreyscaleFunction gs_function = new JavaImageFunctionsPanorama.ConvertToGreyscaleFunction();
                JavaImageProcessing.applyFunction(gs_function, bitmaps.get(i), gs_bitmap, 0, 0, width, height);
                if( MyDebug.LOG )
                    Log.d(TAG, "### autoAlignmentByFeature: time after ConvertToGreyscaleFunction: " + (System.currentTimeMillis() - time_s));

                if( MyDebug.LOG )
                    Log.d(TAG, "compute derivatives");
                Bitmap ix_bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8);
                Bitmap iy_bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8);
                JavaImageFunctionsPanorama.ComputeDerivativesFunction derivatives_function = new JavaImageFunctionsPanorama.ComputeDerivativesFunction(ix_bitmap, iy_bitmap, gs_bitmap);
                JavaImageProcessing.applyFunction(derivatives_function, null, null, 0, 0, width, height);
                if( MyDebug.LOG )
                    Log.d(TAG, "### autoAlignmentByFeature: time after ComputeDerivativesFunction: " + (System.currentTimeMillis() - time_s));

                gs_bitmap.recycle();

                if( MyDebug.LOG )
                    Log.d(TAG, "call corner detector script for image: " + i);
                strength_rgbf = new float[width*height]; // floating point format
                JavaImageFunctionsPanorama.CornerDetectorFunction corner_detector_function = new JavaImageFunctionsPanorama.CornerDetectorFunction(strength_rgbf, ix_bitmap, iy_bitmap);
                JavaImageProcessing.applyFunction(corner_detector_function, null, null, 0, 0, width, height);
                if( MyDebug.LOG )
                    Log.d(TAG, "### autoAlignmentByFeature: time after CornerDetectorFunction: " + (System.currentTimeMillis() - time_s));

                ix_bitmap.recycle();
                iy_bitmap.recycle();
            }

            if( MyDebug.LOG )
                Log.d(TAG, "find local maxima for image: " + i);
            //final int n_y_chunks = 1;
            final int n_y_chunks = 2;
            //final int n_y_chunks = 3;
            //final int n_y_chunks = 4;
            //final int total_max_corners = 500;
            final int total_max_corners = 200;
            final int max_corners = total_max_corners/n_y_chunks;
            final int min_corners = max_corners/2;
            byte [] bytes = new byte[width*height];

            List<Point> all_points = new ArrayList<>();
            for(int cy=0;cy<n_y_chunks;cy++) {
                if( MyDebug.LOG )
                    Log.d(TAG, ">>> find corners, chunk " + cy + " / " + n_y_chunks);
                float threshold = 5000000.0f;
                // setting a min_threshold fixes testPanorama11, also helps testPanorama1
                // note that this needs to be at least 1250000.0f - at 625000.0f, testPanorama1
                // still has problems and in fact ends up being worse than having no min threshold
                final float min_threshold = 1250000.0f;
                //final float min_threshold = 625000.0f;
                float low_threshold = 0.0f;
                float high_threshold = -1.0f;
                int start_y = (cy*height)/n_y_chunks;
                int stop_y = ((cy+1)*height)/n_y_chunks;
                if( MyDebug.LOG ) {
                    Log.d(TAG, "    start_y: " + start_y);
                    Log.d(TAG, "    stop_y: " + stop_y);
                }
                final int max_iter = 10;
                for(int count=0;;count++) {
                    if( MyDebug.LOG )
                        Log.d(TAG, "### attempt " + count + " try threshold: " + threshold + " [ " + low_threshold + " : " + high_threshold + " ]");

                    JavaImageFunctionsPanorama.LocalMaximumFunction function = new JavaImageFunctionsPanorama.LocalMaximumFunction(strength_rgbf, bytes, width, height, threshold);
                    JavaImageProcessing.applyFunction(function, null, null, 0, 0, width, height);

                    // find points
                    List<Point> points = new ArrayList<>();
                    for(int y=Math.max(start_y, feature_descriptor_radius);y<Math.min(stop_y, height-feature_descriptor_radius);y++) {
                        for(int x=feature_descriptor_radius;x<width-feature_descriptor_radius;x++) {
                            int j = y*width + x;
                            // remember, bytes are signed!
                            if( bytes[j] != 0 ) {
                                Point point = new Point(x, y);
                                points.add(point);
                            }
                        }
                    }
                    if( MyDebug.LOG )
                        Log.d(TAG, "    " + points.size() + " points");
                    if( points.size() >= min_corners && points.size() <= max_corners ) {
                        all_points.addAll(points);
                        break;
                    }
                    else if( points.size() < min_corners ) {
                        if( threshold <= min_threshold ) {
                            if( MyDebug.LOG )
                                Log.d(TAG, "    hit minimum threshold: " + threshold);
                            all_points.addAll(points);
                            break;
                        }
                        else if( count+1 == max_iter ) {
                            if( MyDebug.LOG )
                                Log.d(TAG, "    too few points but hit max iterations: " + points.size());
                            all_points.addAll(points);
                            //if( true )
                            //    throw new RuntimeException("too few points: " + points.size()); // test
                            break;
                        }
                        else {
                            high_threshold = threshold;
                            threshold = 0.5f * ( low_threshold + threshold );
                            if( MyDebug.LOG )
                                Log.d(TAG, "    reduced threshold to: " + threshold);
                            /*if( low_threshold == 0.0f ) {
                                throw new RuntimeException();
                            }*/
                            /*if( count == 0 ) {
                                throw new RuntimeException();
                            }*/
                        }
                    }
                    else if( count+1 == max_iter ) {
                        if( MyDebug.LOG )
                            Log.d(TAG, "    too many points but hit max iterations: " + points.size());
                        // arbitrarily take a subset
                        points.subList(max_corners,points.size()).clear();
                        all_points.addAll(points);
                        //if( true )
                        //    throw new RuntimeException("too many points: " + points.size()); // test
                        break;
                    }
                    else {
                        low_threshold = threshold;
                        if( high_threshold < 0.0f ) {
                            threshold *= 10.0f;
                        }
                        else
                            threshold = 0.5f * ( threshold + high_threshold );
                        if( MyDebug.LOG )
                            Log.d(TAG, "    increased threshold to: " + threshold);
                    }
                }
            }
            points_arrays[i] = all_points.toArray(new Point[0]);

            if( MyDebug.LOG )
                Log.d(TAG, "### image: " + i + " has " + points_arrays[i].length + " points");
        }
        if( MyDebug.LOG )
            Log.d(TAG, "### autoAlignmentByFeature: time after feature detection: " + (System.currentTimeMillis() - time_s));

        // if we have too few good corners, risk of getting a poor match
        final int min_required_corners = 10;
        if( points_arrays[0].length < min_required_corners || points_arrays[1].length < min_required_corners ) {
            if( MyDebug.LOG )
                Log.d(TAG, "too few points!");
            /*if( true )
                throw new RuntimeException();*/

            return new AutoAlignmentByFeatureResult(0, 0, 0.0f, 1.0f);
        }

        // generate candidate matches
        //noinspection UnnecessaryLocalVariable
        final int max_match_dist_x = width;
        final int max_match_dist_y = height/16;
        final int max_match_dist2 = max_match_dist_x*max_match_dist_x + max_match_dist_y*max_match_dist_y;
        if( MyDebug.LOG ) {
            Log.d(TAG, "max_match_dist_x: " + max_match_dist_x);
            Log.d(TAG, "max_match_dist_y: " + max_match_dist_y);
            Log.d(TAG, "max_match_dist2: " + max_match_dist2);
        }
        List<FeatureMatch> matches = new ArrayList<>();
        for(int i=0;i<points_arrays[0].length;i++) {
            int x0 = points_arrays[0][i].x;
            int y0 = points_arrays[0][i].y;
            for(int j=0;j<points_arrays[1].length;j++) {
                int x1 = points_arrays[1][j].x;
                int y1 = points_arrays[1][j].y;
                // only consider a match if close enough in actual distance
                int dx = x1 - x0;
                int dy = y1 - y0;
                int dist2 = dx*dx + dy*dy;
                if( dist2 < max_match_dist2 )
                {
                    FeatureMatch match = new FeatureMatch(i, j);
                    matches.add(match);
                }
            }
        }
        if( MyDebug.LOG )
            Log.d(TAG, "### possible matches: " + matches.size());
        if( MyDebug.LOG )
            Log.d(TAG, "### autoAlignmentByFeature: time after finding possible matches: " + (System.currentTimeMillis() - time_s));

        // compute distances between matches
        {
            final int wid = 2*feature_descriptor_radius+1;
            final int wid2 = wid*wid;
            int [] pixels0 = new int[points_arrays[0].length*wid2];
            int [] pixels1 = new int[points_arrays[1].length*wid2];
            for(int i=0;i<points_arrays[0].length;i++) {
                int x = points_arrays[0][i].x;
                int y = points_arrays[0][i].y;
                bitmaps.get(0).getPixels(pixels0, i*wid2, wid, x - feature_descriptor_radius, y - feature_descriptor_radius, wid, wid);
            }
            for(int i=0;i<points_arrays[1].length;i++) {
                int x = points_arrays[1][i].x;
                int y = points_arrays[1][i].y;
                bitmaps.get(1).getPixels(pixels1, i*wid2, wid, x - feature_descriptor_radius, y - feature_descriptor_radius, wid, wid);
            }
            // convert to greyscale
            for(int i=0;i<pixels0.length;i++) {
                int pixel = pixels0[i];
                pixels0[i] = (int)(0.3*Color.red(pixel) + 0.59*Color.green(pixel) + 0.11*Color.blue(pixel));
            }
            for(int i=0;i<pixels1.length;i++) {
                int pixel = pixels1[i];
                pixels1[i] = (int)(0.3*Color.red(pixel) + 0.59*Color.green(pixel) + 0.11*Color.blue(pixel));
            }

            final boolean use_smp = true;
            if( use_smp ) {
                // testing shows 2 threads gives slightly better than using more threads, or not using smp
                //int n_threads = Math.min(matches.size(), Runtime.getRuntime().availableProcessors());
                int n_threads = Math.min(matches.size(), 2);
                if( MyDebug.LOG )
                    Log.d(TAG, "n_threads: " + n_threads);
                ComputeDistancesBetweenMatchesThread [] threads = new ComputeDistancesBetweenMatchesThread[n_threads];
                int st_indx = 0;
                for(int i=0;i<n_threads;i++) {
                    int nd_indx = (((i+1)*matches.size())/n_threads);
                    if( MyDebug.LOG )
                        Log.d(TAG, "thread " + i + " from " + st_indx + " to " + nd_indx);
                    threads[i] = new ComputeDistancesBetweenMatchesThread(matches, st_indx, nd_indx, feature_descriptor_radius, bitmaps, pixels0, pixels1);
                    st_indx = nd_indx;
                }
                // start threads
                if( MyDebug.LOG )
                    Log.d(TAG, "start threads");
                for(int i=0;i<n_threads;i++) {
                    threads[i].start();
                }
                // wait for threads to complete
                if( MyDebug.LOG )
                    Log.d(TAG, "wait for threads to complete");
                try {
                    for(int i=0;i<n_threads;i++) {
                        threads[i].join();
                    }
                }
                catch(InterruptedException e) {
                    MyDebug.logStackTrace(TAG, "ComputeDistancesBetweenMatchesThread threads interrupted", e);
                    Thread.currentThread().interrupt();
                }
                if( MyDebug.LOG )
                    Log.d(TAG, "threads completed");
            }
            else {
                int st_indx = 0, nd_indx = matches.size();
                /*final int wid = 2*feature_descriptor_radius+1;
                final int wid2 = wid*wid;
                int [] pixels0 = new int[wid2];
                int [] pixels1 = new int[wid2];*/
                computeDistancesBetweenMatches(matches, st_indx, nd_indx, feature_descriptor_radius, bitmaps, pixels0, pixels1);
            }
        }
        if( MyDebug.LOG )
            Log.d(TAG, "### autoAlignmentByFeature: time after computing match distances: " + (System.currentTimeMillis() - time_s));

        // sort
        Collections.sort(matches);
        if( MyDebug.LOG )
            Log.d(TAG, "### autoAlignmentByFeature: time after sorting matches: " + (System.currentTimeMillis() - time_s));
        if( MyDebug.LOG ) {
            FeatureMatch best_match = matches.get(0);
            FeatureMatch worst_match = matches.get(matches.size()-1);
            Log.d(TAG, "best match between " + best_match.index0 + " and " + best_match.index1 + " distance: " + best_match.distance);
            Log.d(TAG, "worst match between " + worst_match.index0 + " and " + worst_match.index1 + " distance: " + worst_match.distance);
        }

        // choose matches
        boolean [] rejected0 = new boolean[points_arrays[0].length];
        boolean [] has_matched0 = new boolean[points_arrays[0].length];
        boolean [] has_matched1 = new boolean[points_arrays[1].length];
        List<FeatureMatch> actual_matches = new ArrayList<>();
        //final int n_matches = (int)(matches.size()*0.25f)+1;
        //for(FeatureMatch match : matches) {
        for(int i=0;i<matches.size();i++){
            FeatureMatch match = matches.get(i);
            if( has_matched0[match.index0] || has_matched1[match.index1] ) {
                continue;
            }
            if( MyDebug.LOG ) {
                Log.d(TAG, "    match between " + match.index0 + " and " + match.index1 + " distance: " + match.distance);
            }

            // Lowe's test
            boolean found = false;
            boolean reject = false;
            for(int j=i+1;j<matches.size() && !found;j++) {
                FeatureMatch match2 = matches.get(j);
                if( match.index0 == match2.index0 ) {
                    found = true;
                    float ratio = match.distance / match2.distance;
                    if( MyDebug.LOG ) {
                        Log.d(TAG, "        next best match for index0 " + match.index0 + " is with " + match2.index1 + " distance: " + match2.distance + " , ratio: " + ratio);
                    }
                    // Need a threshold of 0.8 or less to help testPanorama15 images _5 to _6, otherwise we get too many incorrect
                    // matches in the grass region
                    if( ratio+1.0e-5 > 0.8f ) {
                        if( MyDebug.LOG ) {
                            Log.d(TAG, "        reject due to Lowe's test, ratio: " + ratio);
                        }
                        reject = true;
                    }
                }
            }
            if( reject ) {
                has_matched0[match.index0] = true;
                rejected0[match.index0] = true;
                continue;
            }

            actual_matches.add(match);
            has_matched0[match.index0] = true;
            has_matched1[match.index1] = true;
            /*if( actual_matches.size() == n_matches ) {
                // only use best matches
                break;
            }*/
        }
        if( MyDebug.LOG )
            Log.d(TAG, "### autoAlignmentByFeature: time after initial matching: " + (System.currentTimeMillis() - time_s));
        if( MyDebug.LOG )
            Log.d(TAG, "### found: " + actual_matches.size() + " matches");
        Log.d(TAG, "### autoAlignmentByFeature: time after finding possible matches: " + (System.currentTimeMillis() - time_s));

        // but now choose only best actual matches
        // using 0.4 rather than 0.7 helps testPanorama15 images _5 to _6, to get rid of incorrect grass matches (together with Lowe's test)
        //int n_matches = (int)(actual_matches.size()*0.1)+1;
        int n_matches = (int)(actual_matches.size()*0.4)+1;
        //int n_matches = (int)(actual_matches.size()*0.7)+1;
        // but don't want too few matches - need at least 4 to get a good transform for testPanorama18, images _2 to _3;
        // and at least 5 to get good transform for testPanorama30_galaxys10e, images _0 to _1
        //final int n_minimum_matches_c = 4;
        final int n_minimum_matches_c = 5;
        /*if( n_matches < n_minimum_matches_c ) {
            throw new RuntimeException("n_matches: " + n_matches);
        }*/
        n_matches = Math.max(n_minimum_matches_c, n_matches);
        if( n_matches < actual_matches.size() )
            actual_matches.subList(n_matches,actual_matches.size()).clear();
        if( MyDebug.LOG )
            Log.d(TAG, "### resized to: " + actual_matches.size() + " actual matches");
        // need to reset has_matched arrays
        has_matched0 = new boolean[points_arrays[0].length];
        has_matched1 = new boolean[points_arrays[1].length];
        for(FeatureMatch match : actual_matches) {
            has_matched0[match.index0] = true;
            has_matched1[match.index1] = true;
            if( MyDebug.LOG )
                Log.d(TAG, "    actual match between " + match.index0 + " and " + match.index1 + " distance: " + match.distance);
        }
        if( MyDebug.LOG )
            Log.d(TAG, "### autoAlignmentByFeature: time after choosing best matches: " + (System.currentTimeMillis() - time_s));

        if( actual_matches.isEmpty() ) {
            if( MyDebug.LOG )
                Log.d(TAG, "no matches!");
            /*if( true )
                throw new RuntimeException();*/

            return new AutoAlignmentByFeatureResult(0, 0, 0.0f, 1.0f);
        }

        final boolean use_ransac = true;
        //final boolean use_ransac = false;
        //final boolean estimate_rotation = false;
        final boolean estimate_rotation = true;
        final boolean estimate_y_scale = false;
        //final boolean estimate_y_scale = true;
        //final boolean estimate_rotation = debug_index < 3;
        boolean use_rotation = false;
        boolean use_y_scale = false;
        final float max_y_scale = 1.05f + 1.0e-5f;

        // needed a larger min_rotation_dist of Math.max(width, height)/4.0f to help testPanorama15 images _5 to _6, otherwise
        // we risk choose matches that are too close, and getting an incorrect rotation
        //final float min_rotation_dist = Math.max(5.0f, Math.max(width, height)/32.0f);
        final float min_rotation_dist = Math.max(5.0f, Math.max(width, height)/4.0f);
        if( MyDebug.LOG )
            Log.d(TAG, "min_rotation_dist: " + min_rotation_dist);
        //final float min_rotation_dist2 = 1.0e-5f;
        final float min_rotation_dist2 = min_rotation_dist*min_rotation_dist;

        List<FeatureMatch> ransac_matches = new ArrayList<>(); // used for debugging: the matches that were used to define the transform
        if( use_ransac ) {
            // RANSAC
            List<FeatureMatch> best_inliers = new ArrayList<>();
            List<FeatureMatch> inliers = new ArrayList<>();
            //final float max_inlier_dist = 2.01f;
            //final float max_inlier_dist = 5.01f;
            //final float max_inlier_dist = 10.01f;
            //final float max_inlier_dist = 20.01f;
            //final float max_inlier_dist = Math.max(10.01f, Math.max(width, height)/100.0f);
            final float max_inlier_dist = Math.max(5.01f, Math.max(width, height)/100.0f);
            //final float max_inlier_dist = Math.max(2.51f, Math.max(width, height)/200.0f);
            //final float max_inlier_dist = Math.max(1.26f, Math.max(width, height)/400.0f);
            if( MyDebug.LOG )
                Log.d(TAG, "max_inlier_dist: " + max_inlier_dist);
            final float max_inlier_dist2 = max_inlier_dist*max_inlier_dist;
            for(int i=0;i<actual_matches.size();i++) {
                FeatureMatch match = actual_matches.get(i);

                {
                    // compute exact translation from the i-th match only
                    int candidate_offset_x = points_arrays[1][match.index1].x - points_arrays[0][match.index0].x;
                    int candidate_offset_y = points_arrays[1][match.index1].y - points_arrays[0][match.index0].y;
                    // find the inliers from this
                    inliers.clear();
                    for(FeatureMatch other_match : actual_matches) {
                        int x0 = points_arrays[0][other_match.index0].x;
                        int y0 = points_arrays[0][other_match.index0].y;
                        int x1 = points_arrays[1][other_match.index1].x;
                        int y1 = points_arrays[1][other_match.index1].y;
                        int transformed_x0 = x0 + candidate_offset_x;
                        int transformed_y0 = y0 + candidate_offset_y;
                        float dx = transformed_x0 - x1;
                        float dy = transformed_y0 - y1;
                        float error2 = dx*dx + dy*dy;
                        if( error2 + 1.0e-5 <= max_inlier_dist2 ) {
                            inliers.add(other_match);
                        }
                    }
                    if( inliers.size() > best_inliers.size() ) {
                        // found an improved model!
                        if( MyDebug.LOG )
                            Log.d(TAG, "match " + i + " gives better translation model: " + inliers.size() + " inliers vs " + best_inliers.size());
                        ransac_matches.clear();
                        ransac_matches.add(match);
                        best_inliers.clear();
                        best_inliers.addAll(inliers);
                        use_rotation = false;
                        use_y_scale = false;
                        if( best_inliers.size() == actual_matches.size() ) {
                            if( MyDebug.LOG )
                                Log.d(TAG, "all matches are inliers");
                            // no point trying any further
                            break;
                        }
                    }
                }

                if( estimate_rotation ) {
                    // compute exact rotation and translation
                    // we need two points, so compare to every other point
                    for(int j=0;j<i;j++) {
                        FeatureMatch match2 = actual_matches.get(j);
                        final int c0_x = (points_arrays[0][match.index0].x + points_arrays[0][match2.index0].x)/2;
                        final int c0_y = (points_arrays[0][match.index0].y + points_arrays[0][match2.index0].y)/2;
                        final int c1_x = (points_arrays[1][match.index1].x + points_arrays[1][match2.index1].x)/2;
                        final int c1_y = (points_arrays[1][match.index1].y + points_arrays[1][match2.index1].y)/2;
                        // model is a (scale about c0, followed by) rotation about c0, followed by translation
                        final float dx0 = (points_arrays[0][match.index0].x - points_arrays[0][match2.index0].x);
                        final float dy0 = (points_arrays[0][match.index0].y - points_arrays[0][match2.index0].y);
                        final float dx1 = (points_arrays[1][match.index1].x - points_arrays[1][match2.index1].x);
                        final float dy1 = (points_arrays[1][match.index1].y - points_arrays[1][match2.index1].y);
                        final float mag_sq0 = dx0*dx0 + dy0*dy0;
                        final float mag_sq1 = dx1*dx1 + dy1*dy1;
                        if( mag_sq0 < min_rotation_dist2 || mag_sq1 < min_rotation_dist2 ) {
                            continue;
                        }
                        //final float min_height = 0.25f*height;
                        //final float max_height = 0.75f*height;
                        final float min_height = 0.3f*height;
                        final float max_height = 0.7f*height;
                        if( points_arrays[0][match.index0].y < min_height || points_arrays[0][match.index0].y > max_height ||
                                points_arrays[1][match.index1].y < min_height || points_arrays[1][match.index1].y > max_height ||
                                points_arrays[0][match2.index0].y < min_height || points_arrays[0][match2.index0].y > max_height ||
                                points_arrays[1][match2.index1].y < min_height || points_arrays[1][match2.index1].y > max_height
                                ) {
                            // for testPanorama28 - can get poor rotations if using matches too low or high, as photos more likely to be distorted
                            // also helps testPanorama31, testPanorama34, testPanorama35
                            continue;
                        }

                        /*float y_scale = 1.0f;
                        boolean found_y_scale = false;
                        if( estimate_y_scale && Math.abs(dy0) > min_rotation_dist && Math.abs(dy1) > min_rotation_dist ) {
                            y_scale = dy1 / dy0;
                            if( y_scale <= max_y_scale && y_scale >= 1.0f/max_y_scale ) {
                                found_y_scale = true;
                            }
                            else {
                                y_scale = 1.0f;
                            }
                            dy0 *= y_scale;
                        }*/

                        float angle = (float)(Math.atan2(dy1, dx1) - Math.atan2(dy0, dx0));
                        if( angle < -Math.PI )
                            angle += (float) (2.0f*Math.PI);
                        else if( angle > Math.PI )
                            angle -= (float) (2.0f*Math.PI);
                        if( Math.abs(angle) > 30.0f*Math.PI/180.0f ) {
                            // reject too large angles
                            continue;
                        }
                        /*if( MyDebug.LOG ) {
                            Log.d(TAG, "ransac: " + i + " , " + j + ": ");
                            Log.d(TAG, "    match 0: " + points_arrays[0][match.index0].x + " , " + points_arrays[0][match.index0].y);
                            Log.d(TAG, "    match 1: " + points_arrays[1][match.index1].x + " , " + points_arrays[1][match.index1].y);
                            Log.d(TAG, "    match2 0: " + points_arrays[0][match2.index0].x + " , " + points_arrays[0][match2.index0].y);
                            Log.d(TAG, "    match2 1: " + points_arrays[1][match2.index1].x + " , " + points_arrays[1][match2.index1].y);
                            Log.d(TAG, "    y_scale: " + y_scale);
                            Log.d(TAG, "    angle: " + angle);
                            Log.d(TAG, "    mag0: " + Math.sqrt(mag_sq0));
                            Log.d(TAG, "    mag1: " + Math.sqrt(mag_sq1));
                        }*/

                        float y_scale = 1.0f;
                        boolean found_y_scale = false;
                        if( estimate_y_scale ) {
                            //int transformed_dx0 = (int)(dx0 * Math.cos(angle) - dy0 * Math.sin(angle));
                            int transformed_dy0 = (int)(dx0 * Math.sin(angle) + dy0 * Math.cos(angle));
                            if( Math.abs(transformed_dy0) > min_rotation_dist && Math.abs(dy1) > min_rotation_dist ) {
                                y_scale = dy1 / transformed_dy0;
                                if( y_scale <= max_y_scale && y_scale >= 1.0f/max_y_scale ) {
                                    found_y_scale = true;
                                }
                                else {
                                    y_scale = 1.0f;
                                }
                            }
                        }

                        // find the inliers from this
                        inliers.clear();
                        for(FeatureMatch other_match : actual_matches) {
                            int x0 = points_arrays[0][other_match.index0].x;
                            int y0 = points_arrays[0][other_match.index0].y;
                            int x1 = points_arrays[1][other_match.index1].x;
                            int y1 = points_arrays[1][other_match.index1].y;
                            x0 -= c0_x;
                            y0 -= c0_y;
                            //y0 *= y_scale;
                            int transformed_x0 = (int)(x0 * Math.cos(angle) - y0 * Math.sin(angle));
                            int transformed_y0 = (int)(x0 * Math.sin(angle) + y0 * Math.cos(angle));
                            // warning "Possibly lossy implicit cast in compound assignment" suppressed:
                            // it's intentional that we multiply int by float, and implicitly cast back to int
                            // (the suggested solution is to first cast the float to int before multiplying, which
                            // we don't want)
                            //noinspection lossy-conversions
                            transformed_y0 *= y_scale;
                            transformed_x0 += c1_x;
                            transformed_y0 += c1_y;

                            float dx = transformed_x0 - x1;
                            float dy = transformed_y0 - y1;
                            /*if( MyDebug.LOG ) {
                                if( other_match == match )
                                    Log.d(TAG, "    ransac on match: " + i + " , " + j + " : " + dx + " , " + dy);
                                else if( other_match == match2 )
                                    Log.d(TAG, "    ransac on match2: " + i + " , " + j + " : " + dx + " , " + dy);
                            }*/
                            float error2 = dx*dx + dy*dy;
                            if( error2 + 1.0e-5 <= max_inlier_dist2 ) {
                                inliers.add(other_match);
                            }
                        }

                        if( inliers.size() > best_inliers.size() && inliers.size() >= 5 ) {
                            // found an improved model!
                            if( MyDebug.LOG ) {
                                Log.d(TAG, "match " + i + " gives better rotation model: " + inliers.size() + " inliers vs " + best_inliers.size());
                                Log.d(TAG, "    c0_x: " + c0_x + " , c0_y: " + c0_y);
                                Log.d(TAG, "    c1_x: " + c1_x + " , c1_y: " + c1_y);
                                Log.d(TAG, "    dx0: " + dx0 + " , dy0: " + dy0);
                                Log.d(TAG, "    dx1: " + dx1 + " , dy1: " + dy1);
                                Log.d(TAG, "    rotate by " + angle + " about: " + c0_x + " , " + c0_y);
                                Log.d(TAG, "    y scale by " + y_scale);
                                Log.d(TAG, "    translate by: " + (c1_x-c0_x) + " , " + (c1_y-c0_y));
                            }
                            ransac_matches.clear();
                            ransac_matches.add(match);
                            ransac_matches.add(match2);
                            best_inliers.clear();
                            best_inliers.addAll(inliers);
                            use_rotation = true;
                            use_y_scale = found_y_scale;
                            if( best_inliers.size() == actual_matches.size() ) {
                                if( MyDebug.LOG )
                                    Log.d(TAG, "all matches are inliers");
                                // no point trying any further
                                break;
                            }
                        }
                    }

                    if( best_inliers.size() == actual_matches.size() ) {
                        if( MyDebug.LOG )
                            Log.d(TAG, "all matches are inliers");
                        // no point trying any further
                        break;
                    }
                }
            }
            actual_matches = best_inliers;
            if( MyDebug.LOG )
                Log.d(TAG, "### autoAlignmentByFeature: time after RANSAC: " + (System.currentTimeMillis() - time_s));
            if( MyDebug.LOG ) {
                for(FeatureMatch match : actual_matches) {
                    Log.d(TAG, "    after ransac: actual match between " + match.index0 + " and " + match.index1 + " distance: " + match.distance);
                }
            }
        }

        Point [] centres = new Point[2];
        for(int i=0;i<2;i++) {
            centres[i] = new Point();
        }
        for(FeatureMatch match : actual_matches) {
            centres[0].x += points_arrays[0][match.index0].x;
            centres[0].y += points_arrays[0][match.index0].y;
            centres[1].x += points_arrays[1][match.index1].x;
            centres[1].y += points_arrays[1][match.index1].y;
        }
        for(int i=0;i<2;i++) {
            centres[i].x /= actual_matches.size();
            centres[i].y /= actual_matches.size();
        }
        if( MyDebug.LOG ) {
            Log.d(TAG, "centres[0]: " + centres[0].x + " , " + centres[0].y);
            Log.d(TAG, "centres[1]: " + centres[1].x + " , " + centres[1].y);
        }

        int offset_x = centres[1].x - centres[0].x;
        int offset_y = centres[1].y - centres[0].y;
        float rotation = 0.0f;
        float y_scale = 1.0f;

        if( estimate_rotation && use_rotation ) {
            /*if( true )
                throw new RuntimeException(); // test*/

            // first compute an ideal y_scale
            /*if( estimate_y_scale && use_y_scale ) {
                float y_scale_sum = 0.0f;
                int n_y_scale = 0;
                for(FeatureMatch match : actual_matches) {
                    float d0_y = points_arrays[0][match.index0].y - centres[0].y;
                    float d1_y = points_arrays[1][match.index1].y - centres[1].y;
                    if( Math.abs(d0_y) > min_rotation_dist && Math.abs(d1_y) > min_rotation_dist ) {
                        float this_y_scale = d1_y / d0_y;
                        y_scale_sum += this_y_scale;
                        n_y_scale++;
                        if( MyDebug.LOG )
                            Log.d(TAG, "    match has scale: " + this_y_scale);
                    }
                }
                if( n_y_scale > 0 ) {
                    y_scale = y_scale_sum / n_y_scale;
                }
            }*/

            // compute an ideal rotation for a transformation where we rotate about centres[0], and then translate
            float angle_sum = 0.0f;
            int n_angles = 0;
            for(FeatureMatch match : actual_matches) {
                float dx0 = points_arrays[0][match.index0].x - centres[0].x;
                float dy0 = points_arrays[0][match.index0].y - centres[0].y;
                float dx1 = points_arrays[1][match.index1].x - centres[1].x;
                float dy1 = points_arrays[1][match.index1].y - centres[1].y;
                float mag_sq0 = dx0*dx0 + dy0*dy0;
                float mag_sq1 = dx1*dx1 + dy1*dy1;
                if( mag_sq0 < 1.0e-5 || mag_sq1 < 1.0e-5 ) {
                    continue;
                }

                //dy0 *= y_scale;

                float angle = (float)(Math.atan2(dy1, dx1) - Math.atan2(dy0, dx0));
                if( angle < -Math.PI )
                    angle += (float) (2.0f*Math.PI);
                else if( angle > Math.PI )
                    angle -= (float) (2.0f*Math.PI);
                if( MyDebug.LOG )
                    Log.d(TAG, "    match has angle: " + angle);
                angle_sum += angle;
                n_angles++;
            }
            if( n_angles > 0 ) {
                rotation = angle_sum / n_angles;
            }
            //rotation = 0.0f; // test
            //rotation = (float)(0.125*Math.PI); // test
            //centres[1].x = centres[0].x; // test
            //centres[1].y = centres[0].y; // test
            //offset_x = 0; // test
            //offset_y = 0; // test

            if( estimate_y_scale && use_y_scale ) {
                float y_scale_sum = 0.0f;
                int n_y_scale = 0;
                for(FeatureMatch match : actual_matches) {
                    float dx0 = (points_arrays[0][match.index0].x - centres[0].x);
                    float dy0 = (points_arrays[0][match.index0].y - centres[0].y);
                    //float dx1 = (points_arrays[1][match.index1].x - centres[1].x);
                    float dy1 = (points_arrays[1][match.index1].y - centres[1].y);
                    int transformed_dy0 = (int)(dx0 * Math.sin(rotation) + dy0 * Math.cos(rotation));
                    if( Math.abs(transformed_dy0) > min_rotation_dist && Math.abs(dy1) > min_rotation_dist ) {
                        float this_y_scale = dy1 / transformed_dy0;
                        y_scale_sum += this_y_scale;
                        n_y_scale++;
                        if( MyDebug.LOG )
                            Log.d(TAG, "    match has scale: " + this_y_scale);
                    }
                }
                if( n_y_scale > 0 ) {
                    y_scale = y_scale_sum / n_y_scale;
                }
            }

            // but instead we want to (scale and) rotate about the origin and then translate:
            // R[x-c] + c + d = R[x] + (d + c - R[c])
            // Or with scale:
            // // RS[x-c] + c + d = RS[x] + (d + c - RS[c])
            //float rotated_centre_x = (float)(centres[0].x * Math.cos(rotation) - y_scale * centres[0].y * Math.sin(rotation));
            //float rotated_centre_y = (float)(centres[0].x * Math.sin(rotation) + y_scale * centres[0].y * Math.cos(rotation));
            // SR[x-c] + c + d = SR[x] + (d + c - SR[c])
            float rotated_centre_x = (float)(centres[0].x * Math.cos(rotation) - centres[0].y * Math.sin(rotation));
            float rotated_centre_y = (float)(centres[0].x * Math.sin(rotation) + centres[0].y * Math.cos(rotation));
            rotated_centre_y *= y_scale;
            if( MyDebug.LOG ) {
                Log.d(TAG, "offset_x before rotation: " + offset_x);
                Log.d(TAG, "offset_y before rotation: " + offset_y);
                Log.d(TAG, "rotated_centre: " + rotated_centre_x + " , " + rotated_centre_y);
            }
            //noinspection lossy-conversions
            offset_x += centres[0].x - rotated_centre_x;
            //noinspection lossy-conversions
            offset_y += centres[0].y - rotated_centre_y;

        }
        if( MyDebug.LOG )
            Log.d(TAG, "### autoAlignmentByFeature: time after computing transformation: " + (System.currentTimeMillis() - time_s));
        if( MyDebug.LOG ) {
            Log.d(TAG, "offset_x: " + offset_x);
            Log.d(TAG, "offset_y: " + offset_y);
            Log.d(TAG, "rotation: " + rotation);
            Log.d(TAG, "y_scale: " + y_scale);

            Log.d(TAG, "ransac matches are:");
            for(FeatureMatch match : ransac_matches) {
                int x0 = points_arrays[0][match.index0].x;
                int y0 = points_arrays[0][match.index0].y;
                int x1 = points_arrays[1][match.index1].x;
                int y1 = points_arrays[1][match.index1].y;
                Log.d(TAG, "    index : " + match.index0 + " to " + match.index1);
                Log.d(TAG, "        coords " + x0 + " , " + y0 + " to " + x1 + " , " + y1);
                Log.d(TAG, "        distance: " + match.distance);
            }
        }
        /*if( Math.abs(rotation) > 30.0f*Math.PI/180.0f ) {
            // test
            throw new RuntimeException();
        }*/

        if( false && MyDebug.LOG ) {
            // debug:
            Bitmap bitmap = Bitmap.createBitmap(2*width, height, Bitmap.Config.ARGB_8888);
            Paint p = new Paint();
            p.setStyle(Paint.Style.STROKE);
            Canvas canvas = new Canvas(bitmap);

            // draw bitmaps
            canvas.drawBitmap(bitmaps.get(0), 0, 0, p);
            canvas.drawBitmap(bitmaps.get(1), width, 0, p);

            // draw feature points
            for(int i=0;i<2;i++) {
                for(int j=0;j<points_arrays[i].length;j++) {
                    int off_x = (i==0) ? 0 : width;
                    boolean was_matched;
                    if( i == 0 ) {
                        /*if( MyDebug.LOG )
                            Log.d(TAG, "### has_matched0[" + j + "]: " + has_matched0[j]);*/
                        was_matched = has_matched0[j];
                    }
                    else {
                        /*if( MyDebug.LOG )
                            Log.d(TAG, "### has_matched1[" + j + "]: " + has_matched1[j]);*/
                        was_matched = has_matched1[j];
                    }
                    /*if( !was_matched ) {
                        continue;
                    }*/
                    if( i == 0 && rejected0[j] )
                        p.setColor(Color.CYAN);
                    else
                        p.setColor(was_matched ? Color.YELLOW : Color.RED);
                    //canvas.drawCircle(points_arrays[i][j].x + off_x, points_arrays[i][j].y, 5.0f, p);
                    canvas.drawRect(points_arrays[i][j].x + off_x - feature_descriptor_radius - 1, points_arrays[i][j].y - feature_descriptor_radius - 1, points_arrays[i][j].x + off_x + feature_descriptor_radius + 1, points_arrays[i][j].y + feature_descriptor_radius + 1, p);
                }
            }
            // draw matches
            for(FeatureMatch match : actual_matches) {
                int x0 = points_arrays[0][match.index0].x;
                int y0 = points_arrays[0][match.index0].y;
                int x1 = points_arrays[1][match.index1].x;
                int y1 = points_arrays[1][match.index1].y;
                p.setColor(ransac_matches.contains(match) ? Color.BLUE : Color.MAGENTA);
                p.setAlpha((int)(255.0f * (1.0f-match.distance)));
                canvas.drawLine(x0, y0, width + x1, y1, p);

                // also draw where the match is actually translated to
                //int t_cx = (int)(x0 * Math.cos(rotation) - y_scale * y0 * Math.sin(rotation));
                //int t_cy = (int)(x0 * Math.sin(rotation) + y_scale * y0 * Math.cos(rotation));
                int t_cx = (int)(x0 * Math.cos(rotation) - y0 * Math.sin(rotation));
                int t_cy = (int)(x0 * Math.sin(rotation) + y0 * Math.cos(rotation));
                // warning "Possibly lossy implicit cast in compound assignment" suppressed:
                // it's intentional that we multiply int by float, and implicitly cast back to int
                // (the suggested solution is to first cast the float to int before multiplying, which
                // we don't want)
                //noinspection lossy-conversions
                t_cy *= y_scale;
                t_cx += offset_x;
                t_cy += offset_y;
                // draw on right hand side
                t_cx += width;
                p.setColor(Color.GREEN);
                canvas.drawPoint(t_cx, t_cy, p);
            }
            p.setAlpha(255);

            // draw centres
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.CYAN);
            p.setAlpha(127);
            for(int i=0;i<2;i++) {
                int off_x = (i==0) ? 0 : width;
                canvas.drawCircle(centres[i].x + off_x, centres[i].y, 5.0f, p);
                // draw the rotation and scale:
                int dir_r_x = 50, dir_r_y = 0;
                int dir_u_x = 0, dir_u_y = -50;
                if( i == 1 ) {
                    // transform
                    // warning "Possibly lossy implicit cast in compound assignment" suppressed:
                    // it's intentional that we multiply int by float, and implicitly cast back to int
                    // (the suggested solution is to first cast the float to int before multiplying, which
                    // we don't want)
                    //noinspection lossy-conversions
                    dir_r_y *= y_scale;
                    //noinspection lossy-conversions
                    dir_u_y *= y_scale;
                    int n_dir_r_x = (int)(dir_r_x * Math.cos(rotation) - dir_r_y * Math.sin(rotation));
                    int n_dir_r_y = (int)(dir_r_x * Math.sin(rotation) + dir_r_y * Math.cos(rotation));
                    int n_dir_u_x = (int)(dir_u_x * Math.cos(rotation) - dir_u_y * Math.sin(rotation));
                    int n_dir_u_y = (int)(dir_u_x * Math.sin(rotation) + dir_u_y * Math.cos(rotation));
                    dir_r_x = n_dir_r_x;
                    dir_r_y = n_dir_r_y;
                    dir_u_x = n_dir_u_x;
                    dir_u_y = n_dir_u_y;
                }
                canvas.drawLine(centres[i].x + off_x, centres[i].y, centres[i].x + off_x + dir_r_x, centres[i].y + dir_r_y, p);
                canvas.drawLine(centres[i].x + off_x, centres[i].y, centres[i].x + off_x + dir_u_x, centres[i].y + dir_u_y, p);
            }
            // also draw a grid that shows the affect of the offset translation we've chosen
            final int n_x = 3;
            final int n_y = 10;
            p.setColor(Color.BLUE);
            p.setAlpha(127);
            for(int i=0;i<n_x;i++) {
                int cx = (width*(i+1))/(n_x+1);
                for(int j=0;j<n_y;j++) {
                    int cy = (height*(j+1))/(n_y+1);
                    for(int k=0;k<2;k++) {
                        /*int off_x = (k==0) ? 0 : width + offset_x;
                        int off_y = (k==0) ? 0 : offset_y;
                        canvas.drawCircle(cx + off_x, cy + off_y, 5.0f, p);*/
                        int t_cx = cx, t_cy = cy;
                        if( k == 1 ) {
                            // transform
                            //t_cx = (int)(cx * Math.cos(rotation) - y_scale * cy * Math.sin(rotation));
                            //t_cy = (int)(cx * Math.sin(rotation) + y_scale * cy * Math.cos(rotation));
                            t_cx = (int)(cx * Math.cos(rotation) - cy * Math.sin(rotation));
                            t_cy = (int)(cx * Math.sin(rotation) + cy * Math.cos(rotation));
                            // warning "Possibly lossy implicit cast in compound assignment" suppressed:
                            // it's intentional that we multiply int by float, and implicitly cast back to int
                            // (the suggested solution is to first cast the float to int before multiplying, which
                            // we don't want)
                            //noinspection lossy-conversions
                            t_cy *= y_scale;
                            t_cx += offset_x;
                            t_cy += offset_y;
                            // draw on right hand side
                            t_cx += width;
                        }
                        canvas.drawCircle(t_cx, t_cy, 5.0f, p);
                    }
                }
            }
            p.setAlpha(255);

            File file = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM) + "/matched_bitmap_" + debug_index + ".png");
            try {
                OutputStream outputStream = new FileOutputStream(file);
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream);
                outputStream.close();
                main_activity.getStorageUtils().broadcastFile(file, true, false, true, false, null);
            }
            catch(IOException e) {
                MyDebug.logStackTrace(TAG, "failed to save file", e);
            }
            bitmap.recycle();
        }

        if( MyDebug.LOG )
            Log.d(TAG, "### autoAlignmentByFeature: total time: " + (System.currentTimeMillis() - time_s));
        return new AutoAlignmentByFeatureResult(offset_x, offset_y, rotation, y_scale);
    }

    /*private Bitmap blend_panorama_alpha(Bitmap lhs, Bitmap rhs) {
        int width = lhs.getWidth();
        int height = lhs.getHeight();
        if( width != rhs.getWidth() ) {
            Log.e(TAG, "bitmaps have different widths");
            throw new RuntimeException();
        }
        else if( height != rhs.getHeight() ) {
            Log.e(TAG, "bitmaps have different heights");
            throw new RuntimeException();
        }
        Paint p = new Paint();
        Rect rect = new Rect();
        Bitmap blended_bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas blended_canvas = new Canvas(blended_bitmap);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        for(int x=0;x<width;x++) {
            rect.set(x, 0, x+1, height);

            // left hand blend
            // if x=0: frac=1
            // if x=width-1: frac=0
            float frac = (width-1.0f-x)/(width-1.0f);
            p.setAlpha((int)(255.0f*frac));
            blended_canvas.drawBitmap(lhs, rect, rect, p);

            // right hand blend
            // if x=0: frac=0
            // if x=width-1: frac=1
            frac = ((float)x)/(width-1.0f);
            p.setAlpha((int)(255.0f*frac));
            blended_canvas.drawBitmap(rhs, rect, rect, p);
        }
        return blended_bitmap;
    }*/

    /*private static int nextPowerOf2(int value) {
        int power = 1;
        while( value > power )
            power *= 2;
        return power;
    }*/

    private static int nextMultiple(int value, int multiple) {
        int remainder = value % multiple;
        if( remainder > 0 ) {
            value += multiple - remainder;
        }
        return value;
    }

    private Bitmap createProjectedBitmap(final Rect src_rect_workspace, final Rect dst_rect_workspace, final Bitmap bitmap, final Paint p, final int bitmap_width, final int bitmap_height, final double camera_angle, final int centre_shift_x) {
        Bitmap projected_bitmap = Bitmap.createBitmap(bitmap_width, bitmap_height, Bitmap.Config.ARGB_8888);
        {
            // project
            Canvas projected_canvas = new Canvas(projected_bitmap);
            int prev_x = 0;
            int prev_y0 = -1, prev_y1 = -1;
            for(int x=0;x<bitmap_width;x++) {
                float dx = (float)(x - (bitmap_width/2 + centre_shift_x));
                // rectangular projection:
                //float new_height = bitmap_height * (float)(h / (h * Math.cos(alpha) - dx * Math.sin(alpha)));
                // cylindrical projection:
                float theta = (float)(dx*camera_angle)/(float)bitmap_width;
                float new_height = bitmap_height * (float)Math.cos(theta);

                //float fixed_y_frac = 0.5f;
                //int dst_y0 = (int)(fixed_y_frac*(bitmap_height - new_height) + 0.5f);
                //int dst_y1 = (int)(fixed_y_frac*bitmap_height + (1.0f - fixed_y_frac)*new_height + 0.5f);
                int dst_y0 = (int)((bitmap_height - new_height)/2.0f+0.5f);
                int dst_y1 = (int)((bitmap_height + new_height)/2.0f+0.5f);

                // y_tol: boost performance at the expense of accuracy (but only by up to 1 pixel)
                //final int y_tol = 0;
                final int y_tol = 1;
                if( x == 0 ) {
                    prev_y0 = dst_y0;
                    prev_y1 = dst_y1;
                }
                //else if( dst_y0 != prev_y0 || dst_y1 != prev_y1 ) {
                else if( Math.abs(dst_y0 - prev_y0) > y_tol || Math.abs(dst_y1 - prev_y1) > y_tol ) {
                    src_rect_workspace.set(prev_x, 0, x, bitmap_height);
                    dst_rect_workspace.set(prev_x, dst_y0, x, dst_y1);
                    projected_canvas.drawBitmap(bitmap, src_rect_workspace, dst_rect_workspace, p);
                    prev_x = x;
                    prev_y0 = dst_y0;
                    prev_y1 = dst_y1;
                }

                if( x == bitmap_width-1 ) {
                    // draw last
                    src_rect_workspace.set(prev_x, 0, x+1, bitmap_height);
                    dst_rect_workspace.set(prev_x, dst_y0, x+1, dst_y1);
                    projected_canvas.drawBitmap(bitmap, src_rect_workspace, dst_rect_workspace, p);
                }

                /*src_rect.set(x, 0, x+1, bitmap_height);
                dst_rect.set(x, dst_y0, x+1, dst_y1);

                projected_canvas.drawBitmap(bitmap, src_rect, dst_rect, p);*/
            }
        }
        return projected_bitmap;
    }

    private void renderPanoramaImage(final int i, final int n_bitmaps, final Rect src_rect_workspace, final Rect dst_rect_workspace,
                                     final Bitmap bitmap, final Paint p, final int bitmap_width, final int bitmap_height,
                                     final int blend_hwidth, final int slice_width, final int offset_x,
                                     final Bitmap panorama, final Canvas canvas, final int crop_x0, final int crop_y0,
                                     final int align_x, final int align_y, final int dst_offset_x, final int shift_stop_x, final int centre_shift_x,
                                     final double camera_angle, long time_s) {
        //float alpha = (float)((camera_angle * i)/panorama_pics_per_screen);
        if( MyDebug.LOG ) {
            //Log.d(TAG, "    alpha: " + alpha + " ( " + Math.toDegrees(alpha) + " degrees )");
            Log.d(TAG, "    align_x: " + align_x);
            Log.d(TAG, "    align_y: " + align_y);
            Log.d(TAG, "    dst_offset_x: " + dst_offset_x);
            Log.d(TAG, "    shift_stop_x: " + shift_stop_x);
        }

        if( MyDebug.LOG )
            Log.d(TAG, "### time before projection for " + i + "th bitmap: " + (System.currentTimeMillis() - time_s));
        Bitmap projected_bitmap = createProjectedBitmap(src_rect_workspace, dst_rect_workspace, bitmap, p, bitmap_width, bitmap_height, camera_angle, centre_shift_x);
        if( MyDebug.LOG )
            Log.d(TAG, "### time after projection for " + i + "th bitmap: " + (System.currentTimeMillis() - time_s));

        if( i > 0 && blend_hwidth > 0 ) {
            if( MyDebug.LOG )
                Log.d(TAG, "### time before blending for " + i + "th bitmap: " + (System.currentTimeMillis() - time_s));
            // first blend right hand side of previous image with left hand side of new image
            final int blend_dimension = getBlendDimension();

            // ensure we blend images that are a multiple of blend_dimension
            int blend_width = nextMultiple(2*blend_hwidth, blend_dimension);
            int blend_height = nextMultiple(bitmap_height, blend_dimension);
            if( MyDebug.LOG ) {
                Log.d(TAG, "blend_dimension: " + blend_dimension);
                Log.d(TAG, "blend_hwidth: " + blend_hwidth);
                Log.d(TAG, "bitmap_height: " + bitmap_height);
                Log.d(TAG, "blend_width: " + blend_width);
                Log.d(TAG, "blend_height: " + blend_height);
            }

            // Note that we don't handle the crop_x0 and crop_y0 in the same way: for the x crop, it's
            // important to shift the x coordinate of the blend window to match what we'll blend if not
            // cropping. Otherwise we have problems in testPanorama6 and especially testPanorama28
            // (note, due to instability at the time of writing, testPanorama28 issue was reproduced on
            // Nokia 8, but not Samsung Galaxy S10e).
            // For the y crop, there isn't any advantage to shifting.

            //Bitmap lhs = Bitmap.createBitmap(panorama, offset_x + dst_offset_x - blend_hwidth, 0, 2*blend_hwidth, bitmap_height);
            Bitmap lhs = Bitmap.createBitmap(blend_width, blend_height, Bitmap.Config.ARGB_8888);
            {
                Canvas lhs_canvas = new Canvas(lhs);
                src_rect_workspace.set(offset_x + dst_offset_x - blend_hwidth, 0, offset_x + dst_offset_x + blend_hwidth, bitmap_height);
                // n.b., shouldn't shift by align_x, align_y
                src_rect_workspace.offset(-crop_x0, 0);
                dst_rect_workspace.set(0, 0, blend_width, blend_height);
                lhs_canvas.drawBitmap(panorama, src_rect_workspace, dst_rect_workspace, p);
            }

            //Bitmap rhs = Bitmap.createBitmap(projected_bitmap, offset_x - blend_hwidth, 0, 2*blend_hwidth, bitmap_height);
            Bitmap rhs = Bitmap.createBitmap(blend_width, blend_height, Bitmap.Config.ARGB_8888);
            {
                Canvas rhs_canvas = new Canvas(rhs);
                src_rect_workspace.set(offset_x - blend_hwidth, 0, offset_x + blend_hwidth, bitmap_height);
                src_rect_workspace.offset(align_x, align_y);
                dst_rect_workspace.set(0, -crop_y0, blend_width, blend_height-crop_y0);
                rhs_canvas.drawBitmap(projected_bitmap, src_rect_workspace, dst_rect_workspace, p);
            }
            if( MyDebug.LOG ) {
                Log.d(TAG, "lhs dimensions: " + lhs.getWidth() + " x " + lhs.getHeight());
                Log.d(TAG, "rhs dimensions: " + rhs.getWidth() + " x " + rhs.getHeight());
            }
            //Bitmap blended_bitmap = blend_panorama_alpha(lhs, rhs);
            Bitmap blended_bitmap = blendPyramids(lhs, rhs);
            /*Bitmap blended_bitmap = Bitmap.createBitmap(2*blend_hwidth, bitmap_height, Bitmap.Config.ARGB_8888);
            Canvas blended_canvas = new Canvas(blended_bitmap);
            p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
            for(int x=0;x<2*blend_hwidth;x++) {
                src_rect_workspace.set(x, 0, x+1, bitmap_height);

                // left hand blend
                // if x=0: frac=1
                // if x=2*blend_width-1: frac=0
                float frac = (2.0f*blend_hwidth-1.0f-x)/(2.0f*blend_hwidth-1.0f);
                p.setAlpha((int)(255.0f*frac));
                blended_canvas.drawBitmap(lhs, src_rect_workspace, src_rect_workspace, p);

                // right hand blend
                // if x=0: frac=0
                // if x=2*blend_width-1: frac=1
                frac = ((float)x)/(2.0f*blend_hwidth-1.0f);
                p.setAlpha((int)(255.0f*frac));
                blended_canvas.drawBitmap(rhs, src_rect_workspace, src_rect_workspace, p);
            }
            p.setAlpha(255); // reset
            p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)); // reset
            */

            // now draw the blended region
            // note it's intentional that we don't shift for crop_y0, see comment above
            canvas.drawBitmap(blended_bitmap, offset_x + dst_offset_x - blend_hwidth - crop_x0, 0, p);

            lhs.recycle();
            rhs.recycle();
            blended_bitmap.recycle();
            if( MyDebug.LOG )
                Log.d(TAG, "### time after blending for " + i + "th bitmap: " + (System.currentTimeMillis() - time_s));
        }

        int start_x = blend_hwidth;
        int stop_x = slice_width+blend_hwidth;
        if( i == 0 )
            start_x = -offset_x;
        if( i == n_bitmaps-1 ) {
            stop_x = slice_width + offset_x;
            stop_x -= align_x; // to undo the shift of src_rect_workspace by align_x below
        }
        stop_x -= shift_stop_x;
        if( MyDebug.LOG ) {
            Log.d(TAG, "    offset_x: " + offset_x);
            Log.d(TAG, "    dst_offset_x: " + dst_offset_x);
            Log.d(TAG, "    start_x: " + start_x);
            Log.d(TAG, "    stop_x: " + stop_x);
        }

        // draw rest of this image
        if( MyDebug.LOG )
            Log.d(TAG, "### time before drawing non-blended region for " + i + "th bitmap: " + (System.currentTimeMillis() - time_s));
        src_rect_workspace.set(offset_x + start_x, 0, offset_x + stop_x, bitmap_height);
        src_rect_workspace.offset(align_x, align_y);
        dst_rect_workspace.set(offset_x + dst_offset_x + start_x - crop_x0, -crop_y0, offset_x + dst_offset_x + stop_x - crop_x0, bitmap_height-crop_y0);
        if( MyDebug.LOG ) {
            Log.d(TAG, "    src_rect_workspace: " + src_rect_workspace);
            Log.d(TAG, "    dst_rect_workspace: " + dst_rect_workspace);
        }
        canvas.drawBitmap(projected_bitmap, src_rect_workspace, dst_rect_workspace, p);
        if( MyDebug.LOG )
            Log.d(TAG, "### time after drawing non-blended region for " + i + "th bitmap: " + (System.currentTimeMillis() - time_s));

        /*
        int start_x = -blend_hwidth;
        int stop_x = slice_width+blend_hwidth;
        if( i == 0 )
            start_x = -offset_x;
        if( i == bitmaps.size()-1 )
            stop_x = slice_width+offset_x;
        stop_x -= align_x;
        if( MyDebug.LOG ) {
            Log.d(TAG, "    start_x: " + start_x);
            Log.d(TAG, "    stop_x: " + stop_x);
        }

        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        for(int x=start_x;x<stop_x;x++) {
            src_rect_workspace.set(offset_x + x, 0, offset_x + x+1, bitmap_height);
            src_rect_workspace.offset(align_x, align_y);
            dst_rect_workspace.set(offset_x + dst_offset_x + x, 0, offset_x + dst_offset_x + x+1, bitmap_height);

            int blend_alpha = 255;
            if( i > 0 && x < blend_hwidth ) {
                // left hand blend
                //blend_alpha = 127;
                // if x=-blend_hwidth: frac=0
                // if x=blend_hwidth-1: frac=1
                float frac = ((float)x+blend_hwidth)/(2*blend_hwidth-1.0f);
                blend_alpha = (int)(255.0f*frac);
                //if( MyDebug.LOG )
                //Log.d(TAG, "    left hand blend_alpha: " + blend_alpha);
            }
            else if( i < bitmaps.size()-1 && x > stop_x-2*blend_hwidth-1 ) {
                // right hand blend
                //blend_alpha = 127;
                // if x=stop_x-2*blend_hwidth: frac=1
                // if x=stop_x-1: frac=0
                float frac = ((float)stop_x-1-x)/(2*blend_hwidth-1.0f);
                blend_alpha = (int)(255.0f*frac);
                //if( MyDebug.LOG )
                //Log.d(TAG, "    right hand blend_alpha: " + blend_alpha);
            }
            p.setAlpha(blend_alpha);

            //canvas.drawBitmap(bitmap, src_rect_workspace, dst_rect_workspace, p);
            canvas.drawBitmap(projected_bitmap, src_rect_workspace, dst_rect_workspace, p);
        }
        p.setAlpha(255); // reset
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)); // reset
        */

        projected_bitmap.recycle();
        /*if( rotated_bitmap != null ) {
            rotated_bitmap.recycle();
        }*/

        /*float x0 = -slice_width/2;
        float new_height0 = bitmap_height * (float)(h / (h * Math.cos(alpha) - x0 * Math.sin(alpha)));
        if( MyDebug.LOG )
            Log.d(TAG, "    new_height0: " + new_height0);

        float x1 = slice_width/2;
        float new_height1 = bitmap_height * (float)(h / (h * Math.cos(alpha) - x1 * Math.sin(alpha)));
        if( MyDebug.LOG )
            Log.d(TAG, "    new_height1: " + new_height1);

        float src_x0 = 0, src_y0 = 0.0f;
        float src_x1 = 0, src_y1 = bitmap_height;
        float src_x2 = slice_width, src_y2 = 0.0f;
        float src_x3 = slice_width, src_y3 = bitmap_height;

        float dst_x0 = src_x0, dst_y0 = (bitmap_height - new_height0)/2.0f;
        float dst_x1 = src_x1, dst_y1 = (bitmap_height + new_height0)/2.0f;
        float dst_x2 = src_x2, dst_y2 = (bitmap_height - new_height1)/2.0f;
        float dst_x3 = src_x3, dst_y3 = (bitmap_height + new_height1)/2.0f;

        float [] src_points = new float[]{src_x0, src_y0, src_x1, src_y1, src_x2, src_y2, src_x3, src_y3};
        float [] dst_points = new float[]{dst_x0, dst_y0, dst_x1, dst_y1, dst_x2, dst_y2, dst_x3, dst_y3};
        if( MyDebug.LOG ) {
            Log.d(TAG, "    src top-left: " + src_x0 + " , " + src_y0);
            Log.d(TAG, "    src bottom-left: " + src_x1 + " , " + src_y1);
            Log.d(TAG, "    src top-right: " + src_x2 + " , " + src_y2);
            Log.d(TAG, "    src bottom-right: " + src_x3 + " , " + src_y3);
            Log.d(TAG, "    dst top-left: " + dst_x0 + " , " + dst_y0);
            Log.d(TAG, "    dst bottom-left: " + dst_x1 + " , " + dst_y1);
            Log.d(TAG, "    dst top-right: " + dst_x2 + " , " + dst_y2);
            Log.d(TAG, "    dst bottom-right: " + dst_x3 + " , " + dst_y3);
        }

        Matrix matrix = new Matrix();
        if( !matrix.setPolyToPoly(src_points, 0, dst_points, 0, 4) ) {
            Log.e(TAG, "failed to create matrix");
            throw new RuntimeException();
        }
        if( MyDebug.LOG )
            Log.d(TAG, "matrix: " + matrix);

        matrix.postTranslate(i*slice_width, 0.0f);

        Bitmap bitmap_slice = Bitmap.createBitmap(bitmap, (bitmap_width - slice_width)/2, 0, slice_width, bitmap_height);
        canvas.drawBitmap(bitmap_slice, matrix, null);
        bitmap_slice.recycle();
        */
    }

    /**
     * @return Returns the ratio between maximum and minimum computed brightnesses.
     */
    private float adjustExposuresLocal(List<Bitmap> bitmaps, int bitmap_width, int bitmap_height, int slice_width, long time_s) {
        final int exposure_hwidth = bitmap_width/10;
        final int offset_x = (bitmap_width - slice_width)/2;

        List<Float> relative_brightness = new ArrayList<>();
        float current_relative_brightness = 1.0f;
        relative_brightness.add(current_relative_brightness);
        float min_relative_brightness = current_relative_brightness;
        float max_relative_brightness = current_relative_brightness;

        if( MyDebug.LOG )
            Log.d(TAG, "### time before computing brightnesses: " + (System.currentTimeMillis() - time_s));

        for(int i=0;i<bitmaps.size()-1;i++) {
            // compute brightness difference between i-th and (i+1)-th images
            Bitmap bitmap_l = bitmaps.get(i);
            Bitmap bitmap_r = bitmaps.get(i+1);
            if( MyDebug.LOG )
                Log.d(TAG, "### time before cropping bitmaps: " + (System.currentTimeMillis() - time_s));

            // scale down for performance
            Matrix scale_matrix = new Matrix();
            scale_matrix.postScale(0.5f, 0.5f);

            //bitmap_l = Bitmap.createBitmap(bitmap_l, offset_x+slice_width-exposure_hwidth, 0, 2*exposure_hwidth, bitmap_height);
            //bitmap_r = Bitmap.createBitmap(bitmap_r, offset_x-exposure_hwidth, 0, 2*exposure_hwidth, bitmap_height);
            bitmap_l = Bitmap.createBitmap(bitmap_l, offset_x+slice_width-exposure_hwidth, 0, 2*exposure_hwidth, bitmap_height, scale_matrix, true);
            bitmap_r = Bitmap.createBitmap(bitmap_r, offset_x-exposure_hwidth, 0, 2*exposure_hwidth, bitmap_height, scale_matrix, true);
            if( MyDebug.LOG )
                Log.d(TAG, "### time after cropping bitmaps: " + (System.currentTimeMillis() - time_s));
            // debug
            /*if( MyDebug.LOG )
            {
                saveBitmap(bitmap_l, "exposure_bitmap_l.jpg");
                saveBitmap(bitmap_r, "exposure_bitmap_r.jpg");
            }*/

            int [] histo_l = hdrProcessor.computeHistogram(bitmap_l, HDRProcessor.HistogramType.HISTOGRAM_TYPE_VALUE);
            HDRProcessor.HistogramInfo histogramInfo_l = hdrProcessor.getHistogramInfo(histo_l);
            int [] histo_r = hdrProcessor.computeHistogram(bitmap_r, HDRProcessor.HistogramType.HISTOGRAM_TYPE_VALUE);
            HDRProcessor.HistogramInfo histogramInfo_r = hdrProcessor.getHistogramInfo(histo_r);

            float brightness_scale = ((float)Math.max(histogramInfo_r.median_brightness, 1)) / (float)Math.max(histogramInfo_l.median_brightness, 1);
            current_relative_brightness *= brightness_scale;
            if( MyDebug.LOG ) {
                Log.d(TAG, "compare brightnesses from images " + i + " to " + (i+1) + ":");
                Log.d(TAG, "    left median: " + histogramInfo_l.median_brightness);
                Log.d(TAG, "    right median: " + histogramInfo_r.median_brightness);
                Log.d(TAG, "    brightness_scale: " + brightness_scale);
                Log.d(TAG, "    current_relative_brightness: " + current_relative_brightness);
            }
            relative_brightness.add(current_relative_brightness);

            min_relative_brightness = Math.min(min_relative_brightness, current_relative_brightness);
            max_relative_brightness = Math.max(max_relative_brightness, current_relative_brightness);

            if( bitmap_l != bitmaps.get(i) )
                bitmap_l.recycle();
            if( bitmap_r != bitmaps.get(i+1) )
                bitmap_r.recycle();
        }

        float ratio_brightnesses = (max_relative_brightness/min_relative_brightness);
        if( MyDebug.LOG ) {
            Log.d(TAG, "min_relative_brightness: " + min_relative_brightness);
            Log.d(TAG, "max_relative_brightness: " + max_relative_brightness);
            Log.d(TAG, "ratio of max to min relative brightness: " + ratio_brightnesses);
        }

        /*
        float avg_relative_brightness = 0.0f;
        int count = 0;
        for(float b : relative_brightness) {
            avg_relative_brightness += b;
            count++;
        }
        avg_relative_brightness /= count;
        if( MyDebug.LOG )
            Log.d(TAG, "avg_relative_brightness: " + avg_relative_brightness);
        */

        if( MyDebug.LOG )
            Log.d(TAG, "### time after computing brightnesses: " + (System.currentTimeMillis() - time_s));

        List<HDRProcessor.HistogramInfo> histogramInfos = new ArrayList<>();
        float mean_median_brightness = 0.0f; // mean of the global median brightnesse
        float mean_equalised_brightness = 0.0f; // mean of the brightnesses if all adjusted to match exposure of the first image
        for(int i=0;i<bitmaps.size();i++) {
            Bitmap bitmap = bitmaps.get(i);
            int [] histo = hdrProcessor.computeHistogram(bitmap, HDRProcessor.HistogramType.HISTOGRAM_TYPE_VALUE);
            HDRProcessor.HistogramInfo histogramInfo = hdrProcessor.getHistogramInfo(histo);
            histogramInfos.add(histogramInfo);
            mean_median_brightness += histogramInfo.median_brightness;
            float equalised_brightness = histogramInfo.median_brightness/relative_brightness.get(i);
            mean_equalised_brightness += equalised_brightness;
            if( MyDebug.LOG ) {
                Log.d(TAG, "image " + i + " has median brightness " + histogramInfo.median_brightness);
                Log.d(TAG, "    and equalised_brightness " + equalised_brightness);
            }
        }
        mean_median_brightness /= bitmaps.size();
        mean_equalised_brightness /= bitmaps.size();
        if( MyDebug.LOG ) {
            Log.d(TAG, "mean_median_brightness: " + mean_median_brightness);
            Log.d(TAG, "mean_equalised_brightness: " + mean_equalised_brightness);
        }

        float avg_relative_brightness = mean_median_brightness / Math.max(mean_equalised_brightness, 1.0f);

        if( MyDebug.LOG )
            Log.d(TAG, "### time after computing global histograms: " + (System.currentTimeMillis() - time_s));

        float min_preferred_scale = 1000.0f, max_preferred_scale = 0.0f;
        for(int i=0;i<bitmaps.size();i++) {
            if( MyDebug.LOG )
                Log.d(TAG, "    adjust exposure for image: " + i);

            Bitmap bitmap = bitmaps.get(i);
            HDRProcessor.HistogramInfo histogramInfo = histogramInfos.get(i);

            int brightness_target = (int)(histogramInfo.median_brightness*avg_relative_brightness/relative_brightness.get(i) + 0.1f);
            brightness_target = Math.min(255, brightness_target);
            if( MyDebug.LOG ) {
                Log.d(TAG, "    image " + i + " has initial brightness_target: " + brightness_target);
                Log.d(TAG, "    median_brightness: " + histogramInfo.median_brightness);
                Log.d(TAG, "    relative_brightness: " + relative_brightness.get(i));
                Log.d(TAG, "    avg_relative_brightness: " + avg_relative_brightness);
            }

            min_preferred_scale = Math.min(min_preferred_scale, brightness_target/(float)histogramInfo.median_brightness);
            max_preferred_scale = Math.max(max_preferred_scale, brightness_target/(float)histogramInfo.median_brightness);
            int min_brightness = (int)(histogramInfo.median_brightness*0.5f+0.5f);
            int max_brightness = (int)(histogramInfo.median_brightness*2.0f+0.5f);
            int this_brightness_target = brightness_target;
            this_brightness_target = Math.max(this_brightness_target, min_brightness);
            this_brightness_target = Math.min(this_brightness_target, max_brightness);
            if( MyDebug.LOG ) {
                Log.d(TAG, "    brightness_target: " + brightness_target);
                Log.d(TAG, "    preferred brightness scale: " + brightness_target / (float) histogramInfo.median_brightness);
                Log.d(TAG, "    this_brightness_target: " + this_brightness_target);
                Log.d(TAG, "    actual brightness scale: " + this_brightness_target / (float) histogramInfo.median_brightness);
            }

            hdrProcessor.brightenImage(bitmap, histogramInfo.median_brightness, histogramInfo.max_brightness, this_brightness_target);
        }
        if( MyDebug.LOG ) {
            Log.d(TAG, "min_preferred_scale: " + min_preferred_scale);
            Log.d(TAG, "max_preferred_scale: " + max_preferred_scale);
            Log.d(TAG, "### time after adjusting brightnesses: " + (System.currentTimeMillis() - time_s));
        }
        /*if( min_preferred_scale < 0.5f || max_preferred_scale > 2.0f ) {
            throw new RuntimeException("");
        }*/

        return ratio_brightnesses;
    }

    /*private void adjustExposures(List<Bitmap> bitmaps, long time_s) {
        List<HDRProcessor.HistogramInfo> histogramInfos = new ArrayList<>();

        float mean_median_brightness = 0.0f;
        List<Integer> median_brightnesses = new ArrayList<>();
        for(int i=0;i<bitmaps.size();i++) {
            Bitmap bitmap = bitmaps.get(i);
            int [] histo = hdrProcessor.computeHistogram(bitmap, false);
            HDRProcessor.HistogramInfo histogramInfo = hdrProcessor.getHistogramInfo(histo);
            histogramInfos.add(histogramInfo);
            mean_median_brightness += histogramInfo.median_brightness;
            median_brightnesses.add(histogramInfo.median_brightness);
            if( MyDebug.LOG ) {
                Log.d(TAG, "image " + i + " has median brightness " + histogramInfo.median_brightness);
            }
        }
        mean_median_brightness /= bitmaps.size();
        final int brightness_target = (int)(mean_median_brightness + 0.1f);
        if( MyDebug.LOG )
            Log.d(TAG, "mean_median_brightness: " + mean_median_brightness);
        if( MyDebug.LOG )
            Log.d(TAG, "### time after computing brightnesses: " + (System.currentTimeMillis() - time_s));
        float min_preferred_scale = 1000.0f, max_preferred_scale = 0.0f;
        for(int i=0;i<bitmaps.size();i++) {
            Bitmap bitmap = bitmaps.get(i);
            HDRProcessor.HistogramInfo histogramInfo = histogramInfos.get(i);
            if( MyDebug.LOG )
                Log.d(TAG, "    adjust exposure for image: " + i);

            // use local average
            //float local_mean_brightness = median_brightnesses.get(i);
            //int count = 1;
            //if( i > 0 ) {
            //    local_mean_brightness += median_brightnesses.get(i-1);
            //    count++;
            //}
            //if( i < bitmaps.size()-1 ) {
            //    local_mean_brightness += median_brightnesses.get(i+1);
            //    count++;
            //}
            //local_mean_brightness /= count;
            //if( MyDebug.LOG )
            //    Log.d(TAG, "    local_mean_brightness: " + local_mean_brightness);
            //final int brightness_target = (int)(local_mean_brightness + 0.1f);

            min_preferred_scale = Math.min(min_preferred_scale, brightness_target/(float)histogramInfo.median_brightness);
            max_preferred_scale = Math.max(max_preferred_scale, brightness_target/(float)histogramInfo.median_brightness);
            int min_brightness = (int)(histogramInfo.median_brightness*2.0f/3.0f+0.5f);
            //int min_brightness = (int)(histogramInfo.median_brightness*1.0f+0.5f);
            int max_brightness = (int)(histogramInfo.median_brightness*1.5f+0.5f);
            int this_brightness_target = brightness_target;
            this_brightness_target = Math.max(this_brightness_target, min_brightness);
            this_brightness_target = Math.min(this_brightness_target, max_brightness);
            if( MyDebug.LOG ) {
                Log.d(TAG, "    brightness_target: " + brightness_target);
                Log.d(TAG, "    preferred brightness scale: " + brightness_target / (float) histogramInfo.median_brightness);
                Log.d(TAG, "    this_brightness_target: " + this_brightness_target);
                Log.d(TAG, "    actual brightness scale: " + this_brightness_target / (float) histogramInfo.median_brightness);
            }

            hdrProcessor.brightenImage(bitmap, histogramInfo.median_brightness, histogramInfo.max_brightness, this_brightness_target);
        }
        if( MyDebug.LOG ) {
            Log.d(TAG, "min_preferred_scale: " + min_preferred_scale);
            Log.d(TAG, "max_preferred_scale: " + max_preferred_scale);
            Log.d(TAG, "### time after adjusting brightnesses: " + (System.currentTimeMillis() - time_s));
        }
    }*/

    private void computePanoramaTransforms(List<Matrix> cumulative_transforms, List<Integer> align_x_values, List<Integer> dst_offset_x_values,
                                           List<Bitmap> bitmaps, final int bitmap_width, final int bitmap_height,
                                           final int offset_x, final int slice_width, final int align_hwidth,
                                           long time_s) throws PanoramaProcessorException {
        Matrix cumulative_transform = new Matrix();
        int align_x = 0, align_y = 0;
        int dst_offset_x = 0;
        //List<Integer> align_y_values = new ArrayList<>();

        final boolean use_auto_align = true;
        //final boolean use_auto_align = false;

        for(int i=0;i<bitmaps.size();i++) {
            if( MyDebug.LOG )
                Log.d(TAG, "process bitmap: " + i);

            double angle_z = 0.0;

            if( use_auto_align && i > 0 ) {
                // autoalignment
                List<Bitmap> alignment_bitmaps = new ArrayList<>();
                //alignment_bitmaps.add( Bitmap.createBitmap(bitmaps.get(i-1), offset_x+slice_width-align_hwidth, 0, 2*align_hwidth, bitmap_height) );
                //alignment_bitmaps.add( Bitmap.createBitmap(bitmaps.get(i), offset_x-align_hwidth, 0, 2*align_hwidth, bitmap_height) );
                // tall:
                if( MyDebug.LOG ) {
                    Log.d(TAG, "    align_x: " + align_x);
                    Log.d(TAG, "    offset_x: " + offset_x);
                    Log.d(TAG, "    slice_width: " + slice_width);
                    Log.d(TAG, "    align_x+offset_x+slice_width-align_hwidth: " + (align_x + offset_x + slice_width - align_hwidth));
                    Log.d(TAG, "    bitmap(i-1) width: " + bitmaps.get(i - 1).getWidth());
                }

                //final boolean use_align_by_feature = false;
                final boolean use_align_by_feature = true;
                float align_downsample = 1.0f;
                if( use_align_by_feature ) {
                    // scale height to 520
                    // although in theory the alignment algorithm should work on any size, it is best to standardise, as most testing
                    // was done where input images had height 2080 or 2048, and the alignment images were downscaled by a factor of 4
                    align_downsample = bitmap_height/520.0f;
                    if( MyDebug.LOG ) {
                        Log.d(TAG, "downscale by: " + align_downsample);
                        Log.d(TAG, "### time before downscaling creating alignment bitmaps for " + i + "th bitmap: " + (System.currentTimeMillis() - time_s));
                    }
                    // snap to power of 2
                    for(int k=0,power=1;k<=4;k++,power*=2) {
                        double ratio = power/align_downsample;
                        if( ratio >= 0.95f && ratio <= 1.05f ) {
                            align_downsample = power;
                            if( MyDebug.LOG )
                                Log.d(TAG, "snapped downscale to: " + align_downsample);
                            break;
                        }
                    }
                }

                int align_bitmap_height = (3*bitmap_height)/4;
                if( MyDebug.LOG )
                    Log.d(TAG, "### time before creating alignment bitmaps for " + i + "th bitmap: " + (System.currentTimeMillis() - time_s));
                // n.b., we add in reverse order, so we find the transformation to map the next image (i) onto the previous image (i-1)
                //alignment_bitmaps.add( Bitmap.createBitmap(bitmaps.get(i), align_x+offset_x-align_hwidth, (bitmap_height-align_bitmap_height)/2, 2*align_hwidth, align_bitmap_height) );
                //alignment_bitmaps.add( Bitmap.createBitmap(bitmaps.get(i-1), align_x+offset_x+slice_width-align_hwidth, (bitmap_height-align_bitmap_height)/2, 2*align_hwidth, align_bitmap_height) );
                Matrix align_scale_matrix = new Matrix();
                align_scale_matrix.postScale(1.0f/align_downsample, 1.0f/align_downsample);
                alignment_bitmaps.add( Bitmap.createBitmap(bitmaps.get(i), align_x+offset_x-align_hwidth, (bitmap_height-align_bitmap_height)/2, 2*align_hwidth, align_bitmap_height, align_scale_matrix, true) );
                alignment_bitmaps.add( Bitmap.createBitmap(bitmaps.get(i-1), align_x+offset_x+slice_width-align_hwidth, (bitmap_height-align_bitmap_height)/2, 2*align_hwidth, align_bitmap_height, align_scale_matrix, true) );
                if( MyDebug.LOG )
                    Log.d(TAG, "### time after creating alignment bitmaps for " + i + "th bitmap: " + (System.currentTimeMillis() - time_s));

                /*if( use_align_by_feature ) {
                    Matrix align_scale_matrix = new Matrix();
                    align_scale_matrix.postScale(1.0f/align_downsample, 1.0f/align_downsample);
                    for(int j=0;j<alignment_bitmaps.size();j++) {
                        Bitmap new_bitmap = Bitmap.createBitmap(alignment_bitmaps.get(j), 0, 0, alignment_bitmaps.get(j).getWidth(), alignment_bitmaps.get(j).getHeight(), align_scale_matrix, true);
                        alignment_bitmaps.get(j).recycle();
                        alignment_bitmaps.set(j, new_bitmap);
                    }
                    if( MyDebug.LOG )
                        Log.d(TAG, "### time after downscaling creating alignment bitmaps for " + i + "th bitmap: " + (System.currentTimeMillis() - time_s));
                }*/

                // save bitmaps used for alignments
                /*if( MyDebug.LOG ) {
                    for(int j=0;j<alignment_bitmaps.size();j++) {
                        Bitmap alignment_bitmap = alignment_bitmaps.get(j);
                        saveBitmap(alignment_bitmap, "alignment_bitmap_" + i + "_" + j +".png");
                    }
                }*/

                int this_align_x, this_align_y;
                float y_scale = 1.0f;
                if( MyDebug.LOG )
                    Log.d(TAG, "### time before auto-alignment for " + i + "th bitmap: " + (System.currentTimeMillis() - time_s));
                if( use_align_by_feature ) {
                    PanoramaProcessor.AutoAlignmentByFeatureResult res = autoAlignmentByFeature(alignment_bitmaps.get(0).getWidth(), alignment_bitmaps.get(0).getHeight(), alignment_bitmaps, i);
                    this_align_x = res.offset_x;
                    this_align_y = res.offset_y;
                    angle_z = res.rotation;
                    y_scale = res.y_scale;
                }
                else {
                    final boolean use_mtb = false;
                    //final boolean use_mtb = true;
                    int [] offsets_x = new int[alignment_bitmaps.size()];
                    int [] offsets_y = new int[alignment_bitmaps.size()];
                    hdrProcessor.autoAlignment(offsets_x, offsets_y, alignment_bitmaps.get(0).getWidth(), alignment_bitmaps.get(0).getHeight(), alignment_bitmaps, 0, use_mtb, 8);
                    this_align_x = offsets_x[1];
                    this_align_y = offsets_y[1];
                }
                if( MyDebug.LOG )
                    Log.d(TAG, "### time after auto-alignment for " + i + "th bitmap: " + (System.currentTimeMillis() - time_s));
                // warning "Possibly lossy implicit cast in compound assignment" suppressed:
                // it's intentional that we multiply int by float, and implicitly cast back to int
                // (the suggested solution is to first cast the float to int before multiplying, which
                // we don't want)
                //noinspection lossy-conversions
                this_align_x *= align_downsample;
                //noinspection lossy-conversions
                this_align_y *= align_downsample;
                for(Bitmap alignment_bitmap : alignment_bitmaps) {
                    alignment_bitmap.recycle();
                }
                alignment_bitmaps.clear();
                if( MyDebug.LOG ) {
                    Log.d(TAG, "    this_align_x: " + this_align_x);
                    Log.d(TAG, "    this_align_y: " + this_align_y);
                }

                Matrix this_transform = new Matrix();
                this_transform.postRotate((float)Math.toDegrees(angle_z), align_x+offset_x-align_hwidth, 0);
                this_transform.postScale(1.0f, y_scale);
                this_transform.postTranslate(this_align_x, this_align_y);

                {
                    // first need to shift cumulative_transform so that it's about the origin of the new bitmap
                    cumulative_transform.preTranslate(slice_width, 0.0f);
                    cumulative_transform.postTranslate(-slice_width, 0.0f);

                    cumulative_transform.preConcat(this_transform);
                }

                {
                    /*float [] values = new float[9];
                    cumulative_transform.getValues(values);
                    align_x = - (int)values[Matrix.MTRANS_X];*/

                    float [] points = new float[2];
                    points[0] = bitmap_width/2.0f;
                    points[1] = bitmap_height/2.0f;
                    cumulative_transform.mapPoints(points);
                    float trans_x = points[0] - bitmap_width/2.0f;
                    align_x = - (int)trans_x;
                }

                if( MyDebug.LOG ) {
                    Log.d(TAG, "    align_x is now: " + align_x);
                    Log.d(TAG, "    align_y is now: " + align_y);
                }
            }

            align_x_values.add(align_x);
            //align_y_values.add(align_y);
            dst_offset_x_values.add(dst_offset_x);
            cumulative_transforms.add(new Matrix(cumulative_transform));

            {
                dst_offset_x += slice_width;
                // set back to zero after we've saved them, so we don't use them in the later iterations of this loop
                align_x = 0;
                align_y = 0;
            }
            if( MyDebug.LOG )
                Log.d(TAG, "    dst_offset_x is now: " + dst_offset_x);

            if( MyDebug.LOG )
                Log.d(TAG, "### time after processing " + i + "th bitmap: " + (System.currentTimeMillis() - time_s));
        }
    }

    /** Typically images will have different rotations. Rather than assuming the first image is the
     *  optimal transform (with no rotation), we rotate the transforms to the mean of the rotations.
     *  This is effectively equivalent to rotating the final image to be hopefully more level.
     */
    private void adjustPanoramaTransforms(List<Bitmap> bitmaps, List<Matrix> cumulative_transforms,
                                          int panorama_width, int slice_width, int bitmap_width, int bitmap_height) {
        float [] values = new float[9];

        float min_rotation = 1000, max_rotation = - 1000;
        float sum_rotation = 0.0f;
        for(int i=0;i<bitmaps.size();i++) {
            cumulative_transforms.get(i).getValues(values);
            // get rotation anticlockwise in degrees - https://stackoverflow.com/questions/12256854/get-the-rotate-value-from-matrix-in-android
            float rotation = (float)Math.toDegrees(Math.atan2(values[Matrix.MSKEW_X], values[Matrix.MSCALE_X]));
            if( MyDebug.LOG )
                Log.d(TAG, "bitmap " + i + " has rotation " + rotation + " degrees");
            min_rotation = Math.min(min_rotation, rotation);
            max_rotation = Math.max(max_rotation, rotation);
            sum_rotation += rotation;
        }
        //float mid_rotation = 0.5f*(min_rotation + max_rotation);
        //float mid_rotation = sum_rotation/bitmaps.size();
        if( MyDebug.LOG ) {
            Log.d(TAG, "min_rotation: " + min_rotation + " degrees");
            Log.d(TAG, "max_rotation: " + max_rotation + " degrees");
            //Log.d(TAG, "mid_rotation: " + mid_rotation + " degrees");
        }

        // this method helps testPanorama29
        float [] points = new float[2];
        points[0] = 0.0f;
        points[1] = bitmap_height/2.0f;
        cumulative_transforms.get(0).mapPoints(points);
        float x0 = points[0];
        float y0 = points[1];
        points[0] = bitmap_width-1.0f;
        points[1] = bitmap_height/2.0f;
        cumulative_transforms.get(cumulative_transforms.size()-1).mapPoints(points);
        float x1 = points[0] + (cumulative_transforms.size()-1) * slice_width;
        float y1 = points[1];
        float dx = x1 - x0;
        float dy = y1 - y0;
        float mid_rotation = -(float)Math.toDegrees(Math.atan2(dy, dx));
        if( MyDebug.LOG ) {
            Log.d(TAG, "x0: " + x0);
            Log.d(TAG, "y0: " + y0);
            Log.d(TAG, "x1: " + x1);
            Log.d(TAG, "y1: " + y1);
            Log.d(TAG, "dx: " + dx);
            Log.d(TAG, "dy: " + dy);
            Log.d(TAG, "mid_rotation: " + mid_rotation + " degrees");
        }
        // but don't rotate more than the input transforms - helps testPanorama22
        mid_rotation = Math.max(mid_rotation, min_rotation);
        mid_rotation = Math.min(mid_rotation, max_rotation);
        if( MyDebug.LOG ) {
            Log.d(TAG, "limited mid_rotation to: " + mid_rotation + " degrees");
        }

        // we now apply a rotation of -mid_rotation about what will be the centre of the resultant panoramic image, remembering
        // that each matrix in cumulative_transforms is set up for each input images coordinate space
        for(int i=0;i<bitmaps.size();i++) {
            float centre_x = panorama_width/2.0f - i*slice_width;
            float centre_y = bitmap_height/2.0f;
            // apply a post rotate of mid_rotation clockwise about (centre_x, centre_y)
            cumulative_transforms.get(i).postRotate(mid_rotation, centre_x, centre_y);
            {
                cumulative_transforms.get(i).getValues(values);
                float rotation = (float)Math.toDegrees(Math.atan2(values[Matrix.MSKEW_X], values[Matrix.MSCALE_X]));
                if( MyDebug.LOG )
                    Log.d(TAG, "bitmap " + i + " now has rotation " + rotation + " degrees");
            }
        }
    }

    private void renderPanorama(List<Bitmap> bitmaps, int bitmap_width, int bitmap_height,
                                List<Matrix> cumulative_transforms, List<Integer> align_x_values, List<Integer> dst_offset_x_values,
                                final int blend_hwidth, final int slice_width, final int offset_x,
                                final Bitmap panorama, final int crop_x0, final int crop_y0,
                                final double camera_angle, long time_s) {

        Rect src_rect = new Rect();
        Rect dst_rect = new Rect();
        //Paint p = new Paint();
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        Canvas canvas = new Canvas(panorama);

        for(int i=0;i<bitmaps.size();i++) {
            if( MyDebug.LOG )
                Log.d(TAG, "render bitmap: " + i);
            Bitmap bitmap = bitmaps.get(i);
            int align_x = align_x_values.get(i);
            //int align_y = align_y_values.get(i);
            int align_y = 0;
            int dst_offset_x = dst_offset_x_values.get(i);

            //noinspection UnusedAssignment
            boolean free_bitmap = false;
            int shift_stop_x = align_x;
            int centre_shift_x;

            {
                final boolean shift_transition = true;
                //final boolean shift_transition = false;
                centre_shift_x = - align_x;
                align_x = 0;
                //align_y = 0;
                if( !shift_transition ) {
                    shift_stop_x = 0;
                }

                if( i != 0 && shift_transition ) {
                    int shift_start_x = align_x_values.get(i-1); // +ve means shift to the left
                    dst_offset_x -= shift_start_x;
                    align_x = - shift_start_x;
                    shift_stop_x -= shift_start_x;
                }

                if( align_x != 0 ) {
                    // Bake the alignment into the transform.
                    // Otherwise we have risk that we can transform the image too far off the bitmap, only to try to undo
                    // that translation via align_x in renderPanoramaImage(), which means we get black regions due to having
                    // lost the parts of the image that were translated too far!
                    // This can show up when the blend_hwidth is sufficiently large, and means we get dark bands on the
                    // resultant image.

                    float [] points = new float[2];
                    points[0] = bitmap_width/2.0f;
                    points[1] = bitmap_height/2.0f;
                    cumulative_transforms.get(i).mapPoints(points);
                    int trans_x = (int)(points[0] - bitmap_width/2.0f);

                    int bake_trans_x = -align_x;
                    // ...but on the last image, we don't want to shift too far off screen, as we'll then chop
                    // off part of the image.
                    // See testPanorama19, where without this fix we lose a bit along the right hand side
                    if( i == bitmaps.size()-1 && trans_x < 0 && bake_trans_x + trans_x > 0 ) {
                        bake_trans_x = - trans_x;
                        //if( true )
                        //    throw new RuntimeException(); // test
                    }

                    cumulative_transforms.get(i).postTranslate(bake_trans_x, 0.0f);
                    //if( MyDebug.LOG )
                    //Log.d(TAG, "centre_shift_x: " + centre_shift_x);
                    //if( MyDebug.LOG )
                    //Log.d(TAG, "    align_x: " + align_x);
                    centre_shift_x += bake_trans_x;
                    //if( MyDebug.LOG )
                    //Log.d(TAG, "new centre_shift_x: " + centre_shift_x);
                    align_x += bake_trans_x;
                }

                {
                    Bitmap rotated_bitmap = Bitmap.createBitmap(bitmap_width, bitmap_height, Bitmap.Config.ARGB_8888);
                    Canvas rotated_canvas = new Canvas(rotated_bitmap);
                    rotated_canvas.save();

                    rotated_canvas.setMatrix(cumulative_transforms.get(i));

                    rotated_canvas.drawBitmap(bitmap, 0, 0, p);
                    rotated_canvas.restore();

                    bitmap = rotated_bitmap;
                    /*if( MyDebug.LOG ) {
                        saveBitmap(bitmap, "transformed_bitmap_" + i + ".jpg");
                    }*/
                    free_bitmap = true;
                }
            }

            renderPanoramaImage(i, bitmaps.size(), src_rect, dst_rect,
                    bitmap, p, bitmap_width, bitmap_height,
                    blend_hwidth, slice_width, offset_x,
                    panorama, canvas, crop_x0, crop_y0,
                    align_x, align_y, dst_offset_x, shift_stop_x, centre_shift_x,
                    camera_angle, time_s);

            if( free_bitmap ) {
                bitmap.recycle();
            }

            if( MyDebug.LOG )
                Log.d(TAG, "### time after rendering " + i + "th bitmap: " + (System.currentTimeMillis() - time_s));
        }
    }

    public interface SuperPanoramaTileSource {
        int count();
        Bitmap loadTile(int index);
        default void releaseTile(int index) {
        }
    }

    /** True off-heap native memory buffer (0 bytes on the 512MB ART Java heap!).
     *  Note: On Android ART, ByteBuffer.allocateDirect() allocates a non-movable Java byte[] inside the ART Java heap
     *  via VMRuntime.newNonMovableArray(), causing OutOfMemoryError on large panoramas.
     *  This wrapper uses android.os.SharedMemory (kernel memfd/ashmem mmap, API 27+) with deterministic synchronous
     *  SharedMemory.unmap() + close(), falling back to FileChannel.map() (mmap) on API 23-26, and allocateDirect()
     *  only in headless JVM unit tests.
     */
    static final class NativeOffHeapBuffer {
        private ByteBuffer buffer;
        private SharedMemory sharedMemory;
        private File backingFile;

        private NativeOffHeapBuffer(ByteBuffer buffer, SharedMemory sharedMemory, File backingFile) {
            this.buffer = buffer;
            this.sharedMemory = sharedMemory;
            this.backingFile = backingFile;
        }

        static NativeOffHeapBuffer allocate(String name, int byte_capacity, File cache_dir) {
            if( Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 ) {
                SharedMemory shm = null;
                try {
                    shm = SharedMemory.create(name, byte_capacity);
                    ByteBuffer mapped = shm.mapReadWrite().order(ByteOrder.nativeOrder());
                    return new NativeOffHeapBuffer(mapped, shm, null);
                }
                catch(Throwable t) {
                    if( shm != null ) {
                        try {
                            shm.close();
                        }
                        catch(Throwable ignored) {
                        }
                    }
                    if( MyDebug.LOG ) {
                        Log.w(TAG, "SharedMemory allocation failed for " + name + " (" + byte_capacity + "B), falling back", t);
                    }
                }
            }

            if( cache_dir != null ) {
                File tmp = null;
                try {
                    tmp = File.createTempFile("oc_pano_slab_", ".bin", cache_dir);
                    try( RandomAccessFile raf = new RandomAccessFile(tmp, "rw") ) {
                        raf.setLength(byte_capacity);
                        ByteBuffer mapped = raf.getChannel()
                                .map(FileChannel.MapMode.READ_WRITE, 0, byte_capacity)
                                .order(ByteOrder.nativeOrder());
                        return new NativeOffHeapBuffer(mapped, null, tmp);
                    }
                }
                catch(Throwable t) {
                    if( tmp != null ) {
                        //noinspection ResultOfMethodCallIgnored
                        tmp.delete();
                    }
                    if( MyDebug.LOG ) {
                        Log.w(TAG, "FileChannel.map fallback failed for " + name + " (" + byte_capacity + "B)", t);
                    }
                }
            }

            // Headless JVM unit-test fallback (on desktop HotSpot JVM, allocateDirect is native off-heap)
            ByteBuffer direct = ByteBuffer.allocateDirect(byte_capacity).order(ByteOrder.nativeOrder());
            return new NativeOffHeapBuffer(direct, null, null);
        }

        IntBuffer asIntBuffer() {
            return buffer.asIntBuffer();
        }

        void close() {
            ByteBuffer b = this.buffer;
            this.buffer = null;
            SharedMemory shm = this.sharedMemory;
            this.sharedMemory = null;
            if( Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 ) {
                if( b != null && shm != null ) {
                    try {
                        SharedMemory.unmap(b);
                    }
                    catch(Throwable ignored) {
                    }
                }
                if( shm != null ) {
                    try {
                        shm.close();
                    }
                    catch(Throwable ignored) {
                    }
                }
            }
            File f = this.backingFile;
            this.backingFile = null;
            if( f != null ) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    /** Computes safe native off-heap Super Panorama canvas pixel budget from physical & available system RAM.
     *  With 4-byte/pixel ARGB_8888 SharedMemory slabs (0 MB ART Java heap) + synchronous per-slab unmap during
     *  handoff to demand-paged 4-byte native Bitmap, peak physical RSS is ~4.5 bytes/pixel (budgeted conservatively at 6 B/px).
     */
    public static long computeSuperPanoramaMaxCanvasPixels(long total_mem_bytes, long avail_mem_bytes, boolean low_memory) {
        return computeSuperPanoramaMaxCanvasPixels(total_mem_bytes, avail_mem_bytes, low_memory, 0L);
    }

    public static long computeSuperPanoramaMaxCanvasPixels(long total_mem_bytes, long avail_mem_bytes, boolean low_memory, long tile_reserve_bytes) {
        if( low_memory ) {
            return 36_000_000L;
        }
        final long MB = 1024L * 1024L;
        long reserve_bytes = 1200L * MB; // leave >= 1.2 GB untouched OS headroom
        long from_avail = (avail_mem_bytes > reserve_bytes) ? ((avail_mem_bytes - reserve_bytes) * 60L / 100L) : 0L;
        long from_total = (total_mem_bytes > 0L) ? (total_mem_bytes * 28L / 100L) : 0L;
        long budget_bytes;
        if( avail_mem_bytes > 0L && total_mem_bytes > 0L ) {
            budget_bytes = Math.min(from_total, from_avail);
        }
        else if( total_mem_bytes > 0L ) {
            budget_bytes = from_total / 2L;
        }
        else {
            budget_bytes = 432L * MB; // fallback 72 MP
        }
        if( tile_reserve_bytes > 0L ) {
            budget_bytes = Math.max(216L * MB, budget_bytes - tile_reserve_bytes);
        }
        // ~6 bytes/pixel conservatively covers 4-byte ARGB_8888 SharedMemory slabs + incremental 32MB slab handoff to demand-paged 4-byte Bitmap
        long max_pixels = budget_bytes / 6L;
        // Cap at 400 MP (1.6 GB ARGB_8888 Bitmap), safely below Integer.MAX_VALUE / 4 (~536 MP) so Bitmap.getByteCount() never overflows int32
        return Math.max(36_000_000L, Math.min(400_000_000L, max_pixels));
    }

    private long querySystemMaxCanvasPixels(long tile_reserve_bytes) {
        if( main_activity != null ) {
            try {
                ActivityManager am = (ActivityManager) main_activity.getSystemService(Context.ACTIVITY_SERVICE);
                if( am != null ) {
                    ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                    am.getMemoryInfo(mi);
                    long max_px = computeSuperPanoramaMaxCanvasPixels(mi.totalMem, mi.availMem, mi.lowMemory, tile_reserve_bytes);
                    if( MyDebug.LOG ) {
                        Log.d(TAG, "System RAM total=" + (mi.totalMem / (1024L * 1024L)) + "MB avail=" +
                                (mi.availMem / (1024L * 1024L)) + "MB tileReserve=" + (tile_reserve_bytes / (1024L * 1024L)) +
                                "MB -> max_canvas_pixels=" + max_px);
                    }
                    return max_px;
                }
            }
            catch(Exception e) {
                MyDebug.logStackTrace(TAG, "failed to query MemoryInfo for Super Panorama", e);
            }
        }
        return 120_000_000L;
    }

    // Precomputed 257x4 fixed-point (scale=1024) Catmull-Rom (a=-0.5) bicubic sharpening spline weights
    private static final int [] BICUBIC_LUT = new int[257 * 4];
    static {
        for(int s = 0; s <= 256; s++) {
            float t = s / 256.0f;
            float t2 = t * t;
            float t3 = t2 * t;
            int w0 = Math.round((-0.5f * t + t2 - 0.5f * t3) * 1024.0f);
            int w2 = Math.round((0.5f * t + 2.0f * t2 - 1.5f * t3) * 1024.0f);
            int w3 = Math.round((-0.5f * t2 + 0.5f * t3) * 1024.0f);
            int w1 = 1024 - w0 - w2 - w3; // exact partition of unity (sum == 1024)
            int base = s << 2;
            BICUBIC_LUT[base] = w0;
            BICUBIC_LUT[base + 1] = w1;
            BICUBIC_LUT[base + 2] = w2;
            BICUBIC_LUT[base + 3] = w3;
        }
    }

    /** Streaming 1-tile-at-a-time entry point for Super Panorama directly from compressed JPEG byte arrays,
     *  preventing multi-bitmap Java Heap OutOfMemoryError on large 2D grids (e.g. 4x4, 5x5 at 12MP+).
     */
    public Bitmap superPanoramaJpegs(final List<byte []> jpeg_images,
                                     final List<float []> gyro_rotation_matrices,
                                     final int sample_factor,
                                     float panorama_pics_per_screen,
                                     float camera_angle_x,
                                     float camera_angle_y,
                                     final boolean crop,
                                     int grid_cols,
                                     int grid_rows) throws PanoramaProcessorException {
        return superPanoramaJpegs(jpeg_images, gyro_rotation_matrices, sample_factor, panorama_pics_per_screen,
                camera_angle_x, camera_angle_y, crop, grid_cols, grid_rows, 1.0f);
    }

    public Bitmap superPanoramaJpegs(final List<byte []> jpeg_images,
                                     final List<float []> gyro_rotation_matrices,
                                     final int sample_factor,
                                     float panorama_pics_per_screen,
                                     float camera_angle_x,
                                     float camera_angle_y,
                                     final boolean crop,
                                     int grid_cols,
                                     int grid_rows,
                                     float resolution_scale) throws PanoramaProcessorException {
        if( jpeg_images == null || jpeg_images.isEmpty() ) {
            throw new PanoramaProcessorException(PanoramaProcessorException.INVALID_N_IMAGES);
        }
        final byte [] exif_ref = jpeg_images.get(0);
        SuperPanoramaTileSource source = new SuperPanoramaTileSource() {
            @Override
            public int count() {
                return jpeg_images.size();
            }

            @Override
            public Bitmap loadTile(int index) {
                byte [] data = jpeg_images.get(index);
                if( data == null )
                    return null;
                Bitmap bmp = ImageUtils.loadBitmap(data, false, sample_factor);
                if( bmp != null ) {
                    bmp = ImageUtils.rotateForExif(bmp, exif_ref);
                }
                return bmp;
            }
        };
        return renderSuperPanorama(source, gyro_rotation_matrices, panorama_pics_per_screen,
                camera_angle_x, camera_angle_y, crop, grid_cols, grid_rows, resolution_scale);
    }

    public Bitmap superPanoramaSource(SuperPanoramaTileSource source,
                                      List<float []> gyro_rotation_matrices,
                                      float panorama_pics_per_screen,
                                      float camera_angle_x,
                                      float camera_angle_y,
                                      final boolean crop,
                                      int grid_cols,
                                      int grid_rows,
                                      float resolution_scale) throws PanoramaProcessorException {
        if( source == null || source.count() <= 0 ) {
            throw new PanoramaProcessorException(PanoramaProcessorException.INVALID_N_IMAGES);
        }
        return renderSuperPanorama(source, gyro_rotation_matrices, panorama_pics_per_screen,
                camera_angle_x, camera_angle_y, crop, grid_cols, grid_rows, resolution_scale);
    }

    public static float [] buildIdealSuperPanoramaMatrix(double yaw_rad, double pitch_rad) {
        double cy = Math.cos(yaw_rad);
        double sy = Math.sin(yaw_rad);
        double cp = Math.cos(pitch_rad);
        double sp = Math.sin(pitch_rad);
        // R = R_y(-yaw) * R_x(+pitch) mapping local camera (+X right, +Y up, -Z forward) to world
        return new float[]{
                (float) cy, (float) (-sy * sp), (float) (-sy * cp),
                0.0f,       (float) cp,         (float) (-sp),
                (float) sy, (float) (cy * sp),  (float) (cy * cp)
        };
    }

    private static float [] selectTileRotationMatrix(List<float []> gyro_matrices, int index, double ideal_yaw, double ideal_pitch) {
        float [] ideal = buildIdealSuperPanoramaMatrix(ideal_yaw, ideal_pitch);
        if( gyro_matrices != null && index < gyro_matrices.size() ) {
            float [] m = gyro_matrices.get(index);
            if( m != null && m.length == 9 ) {
                // Forward camera vector (-Z) transformed by m is (-m[2], -m[5], -m[8])
                float gx = -m[2], gy = -m[5], gz = -m[8];
                float ix = -ideal[2], iy = -ideal[5], iz = -ideal[8];
                double g_norm = Math.sqrt(gx * gx + gy * gy + gz * gz);
                if( g_norm > 0.9 && g_norm < 1.1 ) {
                    double dot = (gx * ix + gy * iy + gz * iz) / g_norm;
                    // Use real 3D gyro matrix (capturing exact yaw, pitch & roll at shutter instant)
                    // when within 12 degrees of grid target; otherwise fall back to ideal grid pose
                    // (e.g. for stationary emulator/unit tests using testForceTargetAchieved).
                    if( dot >= Math.cos(Math.toRadians(12.0)) ) {
                        return m;
                    }
                }
            }
        }
        return ideal;
    }

    /** Packs a Super Panorama canvas pixel into 4 bytes (ARGB_8888 layout):
     *  bits 31..24: dist_q (0 = empty/invalid, 1..255 = quantized Voronoi distance from tile optical center)
     *  bits 23..16: R (8-bit)
     *  bits 15..8 : G (8-bit)
     *  bits 7..0  : B (8-bit)
     */
    public static int packSuperPanoramaPixel(int dist_q, int r, int g, int b) {
        return ((dist_q & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    /** Quantizes pixel distance from tile center into 1..255 with 2x2 ordered Bayer dithering so Voronoi seams remain
     *  smooth without contour banding while cutting canvas memory in half (4 bytes/pixel vs 8 bytes/pixel).
     */
    public static int encodeVoronoiDistQ(float dist_px, float dist_to_q, int px, int py) {
        float bayer = ((((px & 1) << 1) | (py & 1)) * 0.25f) + 0.125f;
        int q = (int) (dist_px * dist_to_q + bayer);
        if( q < 0 ) q = 0;
        else if( q > 254 ) q = 254;
        return 1 + q;
    }

    /** Samples anti-aliased luminance of inverse-projected off-heap tile at canvas coordinate (cpx, cpy), or -1 if outside tile. */
    private static int sampleProjectedTileLum(IntBuffer tile_pixels, int bw, int bh, float half_bw, float half_bh,
                                              float f_cam_f, float [] R,
                                              float [] sin_yaw_tab, float [] cos_yaw_tab,
                                              float [] sin_pitch_tab, float [] cos_pitch_tab,
                                              int pano_w, int pano_h, int cpx, int cpy, int margin) {
        if( cpx < 0 || cpx >= pano_w || cpy < 0 || cpy >= pano_h )
            return -1;
        float sp = sin_pitch_tab[cpy];
        float cp = cos_pitch_tab[cpy];
        float vwx = sin_yaw_tab[cpx] * cp;
        float vwz = -cos_yaw_tab[cpx] * cp;

        float vlz = R[2] * vwx + R[5] * sp + R[8] * vwz;
        if( vlz >= -1.0e-3f )
            return -1;
        float inv_z = -f_cam_f / vlz;
        float bx = half_bw + (R[0] * vwx + R[3] * sp + R[6] * vwz) * inv_z;
        float by = half_bh - (R[1] * vwx + R[4] * sp + R[7] * vwz) * inv_z;
        if( bx < margin || bx >= bw - 1 - margin || by < margin || by >= bh - 1 - margin )
            return -1;

        int ix = (int) bx;
        int iy = (int) by;
        int row0 = iy * bw + ix;
        int row1 = row0 + bw;
        int c00 = tile_pixels.get(row0);
        int c10 = tile_pixels.get(row0 + 1);
        int c01 = tile_pixels.get(row1);
        int c11 = tile_pixels.get(row1 + 1);
        int r = (((c00 >> 16) & 0xFF) + ((c10 >> 16) & 0xFF) + ((c01 >> 16) & 0xFF) + ((c11 >> 16) & 0xFF)) >> 2;
        int g = (((c00 >> 8) & 0xFF) + ((c10 >> 8) & 0xFF) + ((c01 >> 8) & 0xFF) + ((c11 >> 8) & 0xFF)) >> 2;
        int b = ((c00 & 0xFF) + (c10 & 0xFF) + (c01 & 0xFF) + (c11 & 0xFF)) >> 2;
        return (r * 77 + g * 150 + b * 29) >> 8;
    }

    private Bitmap renderSuperPanorama(SuperPanoramaTileSource source,
                                       List<float []> gyro_rotation_matrices,
                                       float panorama_pics_per_screen,
                                       float camera_angle_x_deg,
                                       float camera_angle_y_deg,
                                       final boolean crop,
                                       int grid_cols,
                                       int grid_rows,
                                       float resolution_scale) throws PanoramaProcessorException {
        int n_tiles = Math.min(source.count(), grid_cols * grid_rows);
        if( n_tiles <= 0 ) {
            throw new PanoramaProcessorException(PanoramaProcessorException.INVALID_N_IMAGES);
        }

        Bitmap first_bmp = source.loadTile(0);
        if( first_bmp == null ) {
            throw new PanoramaProcessorException(PanoramaProcessorException.INVALID_N_IMAGES);
        }
        if( n_tiles == 1 ) {
            return first_bmp;
        }

        final int bitmap_width = first_bmp.getWidth();
        final int bitmap_height = first_bmp.getHeight();

        // Determine isotropic pinhole focal length in pixels (square camera pixels: f_cam_x == f_cam_y).
        // In portrait orientation (bitmap_width <= bitmap_height), bitmap_width spans the shorter sensor FOV.
        float short_fov_deg = (camera_angle_x_deg > 0.0f) ? Math.min(camera_angle_x_deg, camera_angle_y_deg) : camera_angle_y_deg;
        double tan_half = 2.0 * Math.tan(Math.toRadians(short_fov_deg) / 2.0);
        double f_cam = (bitmap_width <= bitmap_height) ? (bitmap_width / tan_half) : (bitmap_height / tan_half);

        double fov_x_rad = 2.0 * Math.atan(bitmap_width / (2.0 * f_cam));
        double fov_y_rad = 2.0 * Math.atan(bitmap_height / (2.0 * f_cam));
        double step_angle_x = fov_x_rad / panorama_pics_per_screen;
        double step_angle_y = fov_y_rad / panorama_pics_per_screen;

        double c_mid = (grid_cols - 1) / 2.0;
        double r_mid = (grid_rows - 1) / 2.0;
        final float half_bw = bitmap_width / 2.0f;
        final float half_bh = bitmap_height / 2.0f;

        // Precompute per-tile 3x3 camera-to-world rotation matrices and find tight spherical angular bounds
        float [][] tile_matrices = new float[n_tiles][];
        double min_yaw = Double.POSITIVE_INFINITY, max_yaw = Double.NEGATIVE_INFINITY;
        double min_pitch = Double.POSITIVE_INFINITY, max_pitch = Double.NEGATIVE_INFINITY;

        for(int i = 0; i < n_tiles; i++) {
            int r = i / grid_cols;
            int c = (r % 2 == 0) ? (i % grid_cols) : ((grid_cols - 1) - (i % grid_cols));
            double ideal_yaw = (c - c_mid) * step_angle_x;
            double ideal_pitch = (r_mid - r) * step_angle_y;
            float [] R = selectTileRotationMatrix(gyro_rotation_matrices, i, ideal_yaw, ideal_pitch);
            tile_matrices[i] = R;

            for(int sy_i = 0; sy_i <= 4; sy_i++) {
                double by = (bitmap_height - 1) * (sy_i / 4.0);
                double vy = (half_bh - by) / f_cam;
                for(int sx_i = 0; sx_i <= 4; sx_i++) {
                    double bx = (bitmap_width - 1) * (sx_i / 4.0);
                    double vx = (bx - half_bw) / f_cam;
                    double vz = -1.0;

                    double vwx = R[0] * vx + R[1] * vy + R[2] * vz;
                    double vwy = R[3] * vx + R[4] * vy + R[5] * vz;
                    double vwz = R[6] * vx + R[7] * vy + R[8] * vz;
                    double norm = Math.sqrt(vwx * vwx + vwy * vwy + vwz * vwz);

                    double yaw = Math.atan2(vwx, -vwz);
                    while( yaw - ideal_yaw > Math.PI ) yaw -= 2.0 * Math.PI;
                    while( yaw - ideal_yaw < -Math.PI ) yaw += 2.0 * Math.PI;
                    double pitch = Math.asin(Math.max(-1.0, Math.min(1.0, vwy / norm)));

                    if( yaw < min_yaw ) min_yaw = yaw;
                    if( yaw > max_yaw ) max_yaw = yaw;
                    if( pitch < min_pitch ) min_pitch = pitch;
                    if( pitch > max_pitch ) max_pitch = pitch;
                }
            }
        }

        // Pad angular bounds by 8 degrees so multi-row alignment drift never clips outer tiles before auto-crop
        double pad_rad = Math.toRadians(8.0);
        min_yaw -= pad_rad;
        max_yaw += pad_rad;
        min_pitch = Math.max(-0.49 * Math.PI, min_pitch - pad_rad);
        max_pitch = Math.min(0.49 * Math.PI, max_pitch + pad_rad);

        double span_yaw = Math.max(0.05, max_yaw - min_yaw);
        double span_pitch = Math.max(0.05, max_pitch - min_pitch);
        double center_yaw = 0.5 * (min_yaw + max_yaw);
        double center_pitch = 0.5 * (min_pitch + max_pitch);

        // Scale spherical equirectangular canvas using requested resolution multiplier & device native system RAM budget
        final long tile_reserve_bytes = (long) bitmap_width * (long) bitmap_height * 6L;
        final long max_canvas_pixels = querySystemMaxCanvasPixels(tile_reserve_bytes);
        double clamped_scale = Math.max(1.0, Math.min(3.0, resolution_scale));
        double f_pano = f_cam * clamped_scale;
        double est_pixels = (span_yaw * f_pano) * (span_pitch * f_pano);
        if( est_pixels > max_canvas_pixels ) {
            f_pano *= Math.sqrt(max_canvas_pixels / est_pixels);
        }
        // Keep single side within 32,767 px (well within 65,500 px libjpeg-turbo limit)
        double max_side_f = 32767.0 / Math.max(span_yaw, span_pitch);
        if( f_pano > max_side_f ) {
            f_pano = max_side_f;
        }

        final int panorama_width = Math.max(16, (int) Math.round(span_yaw * f_pano));
        final int panorama_height = Math.max(16, (int) Math.round(span_pitch * f_pano));
        final float u0 = panorama_width / 2.0f - (float) (center_yaw * f_pano);
        final float v0 = panorama_height / 2.0f + (float) (center_pitch * f_pano);

        if( MyDebug.LOG ) {
            Log.d(TAG, "Super Panorama canvas (4B/px ARGB_8888 off-heap): " + panorama_width + "x" + panorama_height +
                    " (" + ((long) panorama_width * panorama_height / 1_000_000L) + "MP, " +
                    ((long) panorama_width * panorama_height * 4L / (1024L * 1024L)) + "MB native) f_cam=" + f_cam +
                    " f_pano=" + f_pano + " scale=" + clamped_scale);
        }

        final File cache_dir = (main_activity != null) ? main_activity.getCacheDir() : null;

        // Chunked row-striped true off-heap 32-bit ARGB_8888 SharedMemory slabs (<= 32 MB per slab, 0 MB Java heap):
        // Alpha byte stores quantized Voronoi distance (0=empty, 1..255=valid distance); RGB bytes store full 24-bit color.
        final int rows_per_slab = Math.max(16, (int) ((32L * 1024L * 1024L) / (Math.max(1L, panorama_width) * 4L)));
        final int num_slabs = (panorama_height + rows_per_slab - 1) / rows_per_slab;
        final NativeOffHeapBuffer [] slab_mem = new NativeOffHeapBuffer[num_slabs];
        final IntBuffer [] accum_slabs = new IntBuffer[num_slabs];
        NativeOffHeapBuffer tile_mem = null;

        try {
        for(int s = 0; s < num_slabs; s++) {
            int s_rows = Math.min(rows_per_slab, panorama_height - s * rows_per_slab);
            int byte_cap = s_rows * panorama_width * 4;
            slab_mem[s] = NativeOffHeapBuffer.allocate("oc_pano_s" + s, byte_cap, cache_dir);
            accum_slabs[s] = slab_mem[s].asIntBuffer();
        }

        // Precompute 1D yaw/pitch trig tables (+1 guard element for fast sub-pixel linear interpolation!)
        float [] sin_yaw_tab = new float[panorama_width + 1];
        float [] cos_yaw_tab = new float[panorama_width + 1];
        for(int px = 0; px <= panorama_width; px++) {
            double yaw = (px - u0) / f_pano;
            sin_yaw_tab[px] = (float) Math.sin(yaw);
            cos_yaw_tab[px] = (float) Math.cos(yaw);
        }
        float [] sin_pitch_tab = new float[panorama_height + 1];
        float [] cos_pitch_tab = new float[panorama_height + 1];
        for(int py = 0; py <= panorama_height; py++) {
            double pitch = (v0 - py) / f_pano;
            sin_pitch_tab[py] = (float) Math.sin(pitch);
            cos_pitch_tab[py] = (float) Math.cos(pitch);
        }

        // Reusable single-tile true off-heap SharedMemory pixel buffer (0 MB Java heap even on 50MP 8160x6120 tiles!)
        tile_mem = NativeOffHeapBuffer.allocate("oc_pano_tile", bitmap_width * bitmap_height * 4, cache_dir);
        IntBuffer tile_pixels = tile_mem.asIntBuffer();
        int [] tile_row_buf = new int[bitmap_width];
        final float f_cam_f = (float) f_cam;

        // Track cumulative alignment state across the serpentine grid
        float prev_tx = 0.0f;
        float prev_ty = 0.0f;
        // Scale-adaptive downsample factor (~420 px/radian -> keeps coarse search fast up to 400MP!)
        final int DS = Math.max(1, Math.min(48, (int) Math.round(f_pano / 420.0)));
        final int max_search_px = Math.max(12, (int) Math.round(Math.toRadians(7.0) * f_pano));
        final int seam_half_width = Math.max(6, (int) Math.round(0.012 * f_pano));
        final float edge_feather_px = Math.max(8.0f, 0.03f * Math.min(bitmap_width, bitmap_height));
        final float max_tile_radius = Math.max(16.0f, (float) (0.58 * Math.hypot(fov_x_rad, fov_y_rad) * f_pano));
        final float dist_to_q = 254.0f / max_tile_radius;
        final float q_to_dist = max_tile_radius / 254.0f;

        // Also remember per-row alignment of previous row so serpentine turn-arounds start near the exact row above!
        float [] col_last_tx = new float[grid_cols];
        float [] col_last_ty = new float[grid_cols];
        boolean [] col_has_prev = new boolean[grid_cols];

        for(int i = 0; i < n_tiles; i++) {
            int grid_r = i / grid_cols;
            int grid_c = (grid_r % 2 == 0) ? (i % grid_cols) : ((grid_cols - 1) - (i % grid_cols));

            Bitmap bmp = (i == 0) ? first_bmp : source.loadTile(i);
            first_bmp = null;
            if( bmp == null )
                continue;
            if( bmp.getWidth() != bitmap_width || bmp.getHeight() != bitmap_height ) {
                bmp.recycle();
                source.releaseTile(i);
                throw new PanoramaProcessorException(PanoramaProcessorException.UNEQUAL_SIZES);
            }

            for(int ry = 0; ry < bitmap_height; ry++) {
                bmp.getPixels(tile_row_buf, 0, bitmap_width, 0, ry, bitmap_width, 1);
                tile_pixels.position(ry * bitmap_width);
                tile_pixels.put(tile_row_buf, 0, bitmap_width);
            }
            tile_pixels.position(0);
            bmp.recycle();
            source.releaseTile(i);

            float [] R = tile_matrices[i];
            // Tile optical axis (-R[2], -R[5], -R[8]) projected onto spherical canvas
            double ref_yaw = Math.atan2(-R[2], R[8]);
            while( ref_yaw - center_yaw > Math.PI ) ref_yaw -= 2.0 * Math.PI;
            while( ref_yaw - center_yaw < -Math.PI ) ref_yaw += 2.0 * Math.PI;
            double ref_norm = Math.sqrt(R[2] * R[2] + R[5] * R[5] + R[8] * R[8]);
            double ref_pitch = Math.asin(Math.max(-1.0, Math.min(1.0, -R[5] / Math.max(1.0e-6, ref_norm))));
            final float uc_0 = u0 + (float) (ref_yaw * f_pano);
            final float vc_0 = v0 - (float) (ref_pitch * f_pano);

            // Compute tight unshifted canvas bounding box for tile i
            double t_min_yaw = Double.POSITIVE_INFINITY, t_max_yaw = Double.NEGATIVE_INFINITY;
            double t_min_pitch = Double.POSITIVE_INFINITY, t_max_pitch = Double.NEGATIVE_INFINITY;
            for(int sy_i = 0; sy_i <= 4; sy_i++) {
                double by = (bitmap_height - 1) * (sy_i / 4.0);
                double vy = (half_bh - by) / f_cam;
                for(int sx_i = 0; sx_i <= 4; sx_i++) {
                    double bx = (bitmap_width - 1) * (sx_i / 4.0);
                    double vx = (bx - half_bw) / f_cam;
                    double vz = -1.0;
                    double vwx = R[0] * vx + R[1] * vy + R[2] * vz;
                    double vwy = R[3] * vx + R[4] * vy + R[5] * vz;
                    double vwz = R[6] * vx + R[7] * vy + R[8] * vz;
                    double norm = Math.sqrt(vwx * vwx + vwy * vwy + vwz * vwz);
                    double yaw = Math.atan2(vwx, -vwz);
                    while( yaw - ref_yaw > Math.PI ) yaw -= 2.0 * Math.PI;
                    while( yaw - ref_yaw < -Math.PI ) yaw += 2.0 * Math.PI;
                    double pitch = Math.asin(Math.max(-1.0, Math.min(1.0, vwy / norm)));
                    if( yaw < t_min_yaw ) t_min_yaw = yaw;
                    if( yaw > t_max_yaw ) t_max_yaw = yaw;
                    if( pitch < t_min_pitch ) t_min_pitch = pitch;
                    if( pitch > t_max_pitch ) t_max_pitch = pitch;
                }
            }

            int base_px0 = Math.max(0, (int) Math.floor(u0 + t_min_yaw * f_pano) - 2);
            int base_px1 = Math.min(panorama_width - 1, (int) Math.ceil(u0 + t_max_yaw * f_pano) + 2);
            int base_py0 = Math.max(0, (int) Math.floor(v0 - t_max_pitch * f_pano) - 2);
            int base_py1 = Math.min(panorama_height - 1, (int) Math.ceil(v0 - t_min_pitch * f_pano) + 2);

            // 4-DOF Similarity parameters mapping tile canvas space -> aligned canvas space around (uc_0, vc_0):
            // aligned_x = uc_0 + sim_a*(x - uc_0) - sim_b*(y - vc_0) + sim_tx
            // aligned_y = vc_0 + sim_b*(x - uc_0) + sim_a*(y - vc_0) + sim_ty
            float sim_a = 1.0f;
            float sim_b = 0.0f;
            float prior_tx = prev_tx;
            float prior_ty = prev_ty;
            if( col_has_prev[grid_c] ) {
                if( (grid_r % 2 == 0 && grid_c == 0) || (grid_r % 2 == 1 && grid_c == grid_cols - 1) ) {
                    // First tile of a new serpentine row: inherit drift directly from the tile immediately above!
                    prior_tx = col_last_tx[grid_c];
                    prior_ty = col_last_ty[grid_c];
                }
                else {
                    prior_tx = 0.5f * (prev_tx + col_last_tx[grid_c]);
                    prior_ty = 0.5f * (prev_ty + col_last_ty[grid_c]);
                }
            }
            float sim_tx = prior_tx;
            float sim_ty = prior_ty;

            // 9x9 smooth elastic residual parallax grid (in source-canvas pixels)
            final int MESH_N = 9;
            float [] mesh_dx = new float[MESH_N * MESH_N];
            float [] mesh_dy = new float[MESH_N * MESH_N];
            boolean has_mesh = false;

            float gain_r = 1.0f, gain_g = 1.0f, gain_b = 1.0f;

            // Multi-scale anti-aliased Edge+Luminance alignment + Multi-Patch 4-DOF Similarity RANSAC + Elastic Mesh
            if( i > 0 && base_px1 > base_px0 + 16 * DS && base_py1 > base_py0 + 16 * DS ) {
                // 1. Build anti-aliased 1/DS grayscale + Sobel edge maps for Tile i and padded Canvas window
                int tw = (base_px1 - base_px0 + 1) / DS;
                int th = (base_py1 - base_py0 + 1) / DS;

                int c_win_x0 = Math.max(0, base_px0 + Math.round(prior_tx) - max_search_px);
                int c_win_y0 = Math.max(0, base_py0 + Math.round(prior_ty) - max_search_px);
                int c_win_x1 = Math.min(panorama_width - 1, base_px1 + Math.round(prior_tx) + max_search_px);
                int c_win_y1 = Math.min(panorama_height - 1, base_py1 + Math.round(prior_ty) + max_search_px);
                int cw = (c_win_x1 - c_win_x0 + 1) / DS;
                int ch = (c_win_y1 - c_win_y0 + 1) / DS;

                if( tw >= 16 && th >= 16 && cw >= 16 && ch >= 16 ) {
                    short [] t_lum = new short[tw * th];
                    byte [] t_mask = new byte[tw * th];
                    int sub_step = Math.max(1, DS / 2);

                    for(int ty_i = 0; ty_i < th; ty_i++) {
                        int py_base = base_py0 + ty_i * DS;
                        for(int tx_i = 0; tx_i < tw; tx_i++) {
                            int px_base = base_px0 + tx_i * DS;
                            int sum = 0, cnt = 0;
                            for(int sy = 0; sy < DS; sy += sub_step) {
                                for(int sx = 0; sx < DS; sx += sub_step) {
                                    int l = sampleProjectedTileLum(tile_pixels, bitmap_width, bitmap_height, half_bw, half_bh,
                                            f_cam_f, R, sin_yaw_tab, cos_yaw_tab, sin_pitch_tab, cos_pitch_tab,
                                            panorama_width, panorama_height, px_base + sx, py_base + sy, 6);
                                    if( l >= 0 ) {
                                        sum += l;
                                        cnt++;
                                    }
                                }
                            }
                            if( cnt >= 2 || (DS == 1 && cnt == 1) ) {
                                t_lum[ty_i * tw + tx_i] = (short) (sum / cnt);
                                t_mask[ty_i * tw + tx_i] = 1;
                            }
                        }
                    }

                    short [] c_lum = new short[cw * ch];
                    byte [] c_mask = new byte[cw * ch];
                    for(int cy_i = 0; cy_i < ch; cy_i++) {
                        int py_base = c_win_y0 + cy_i * DS;
                        for(int cx_i = 0; cx_i < cw; cx_i++) {
                            int px_base = c_win_x0 + cx_i * DS;
                            int sum = 0, cnt = 0, needed = 0;
                            for(int sy = 0; sy < DS; sy += sub_step) {
                                int py = py_base + sy;
                                if( py >= panorama_height ) continue;
                                IntBuffer c_slab = accum_slabs[py / rows_per_slab];
                                int roff = (py % rows_per_slab) * panorama_width;
                                for(int sx = 0; sx < DS; sx += sub_step) {
                                    int px = px_base + sx;
                                    if( px >= panorama_width ) continue;
                                    needed++;
                                    int pk = c_slab.get(roff + px);
                                    if( (pk & 0xFF000000) != 0 ) {
                                        int r = (pk >>> 16) & 0xFF;
                                        int g = (pk >>> 8) & 0xFF;
                                        int b = pk & 0xFF;
                                        sum += (r * 77 + g * 150 + b * 29) >> 8;
                                        cnt++;
                                    }
                                }
                            }
                            if( needed > 0 && cnt == needed ) {
                                c_lum[cy_i * cw + cx_i] = (short) (sum / cnt);
                                c_mask[cy_i * cw + cx_i] = 1;
                            }
                        }
                    }

                    // Compute Sobel gradient magnitude maps (only on interior valid cells so frame borders don't create false edges!)
                    short [] t_grad = new short[tw * th];
                    byte [] t_imask = new byte[tw * th];
                    for(int y = 1; y < th - 1; y++) {
                        int ro = y * tw;
                        for(int x = 1; x < tw - 1; x++) {
                            int idx = ro + x;
                            if( t_mask[idx] != 0 && t_mask[idx - 1] != 0 && t_mask[idx + 1] != 0 &&
                                t_mask[idx - tw] != 0 && t_mask[idx + tw] != 0 ) {
                                int gx = Math.abs(t_lum[idx + 1] - t_lum[idx - 1]);
                                int gy = Math.abs(t_lum[idx + tw] - t_lum[idx - tw]);
                                t_grad[idx] = (short) Math.min(510, gx + gy);
                                t_imask[idx] = 1;
                            }
                        }
                    }

                    short [] c_grad = new short[cw * ch];
                    byte [] c_imask = new byte[cw * ch];
                    for(int y = 1; y < ch - 1; y++) {
                        int ro = y * cw;
                        for(int x = 1; x < cw - 1; x++) {
                            int idx = ro + x;
                            if( c_mask[idx] != 0 && c_mask[idx - 1] != 0 && c_mask[idx + 1] != 0 &&
                                c_mask[idx - cw] != 0 && c_mask[idx + cw] != 0 ) {
                                int gx = Math.abs(c_lum[idx + 1] - c_lum[idx - 1]);
                                int gy = Math.abs(c_lum[idx + cw] - c_lum[idx - cw]);
                                c_grad[idx] = (short) Math.min(510, gx + gy);
                                c_imask[idx] = 1;
                            }
                        }
                    }

                    // 2. Wide-range coarse translation search (+/- max_search_px) on edge+luminance map
                    int prior_off_x = Math.round((base_px0 + prior_tx - c_win_x0) / (float) DS);
                    int prior_off_y = Math.round((base_py0 + prior_ty - c_win_y0) / (float) DS);
                    int search_rad_ds = Math.max(4, max_search_px / DS);
                    int coarse_step = Math.max(1, search_rad_ds / 10);

                    int best_off_x = prior_off_x;
                    int best_off_y = prior_off_y;
                    float best_coarse_cost = Float.MAX_VALUE;

                    for(int pass = 0; pass < 2; pass++) {
                        int step = (pass == 0) ? coarse_step : 1;
                        int rad = (pass == 0) ? search_rad_ds : Math.max(2, coarse_step + 1);
                        int cx_center = best_off_x;
                        int cy_center = best_off_y;
                        int sample_stride = (pass == 0) ? 3 : 2;

                        for(int oy = cy_center - rad; oy <= cy_center + rad; oy += step) {
                            for(int ox = cx_center - rad; ox <= cx_center + rad; ox += step) {
                                int y_start = Math.max(1, -oy + 1);
                                int y_end = Math.min(th - 1, ch - 1 - oy);
                                int x_start = Math.max(1, -ox + 1);
                                int x_end = Math.min(tw - 1, cw - 1 - ox);
                                if( y_end - y_start < 6 || x_end - x_start < 6 )
                                    continue;

                                long sum_tl = 0, sum_cl = 0;
                                long sum_gdiff = 0;
                                int cnt = 0;
                                for(int ty_i = y_start; ty_i < y_end; ty_i += sample_stride) {
                                    int tro = ty_i * tw;
                                    int cro = (ty_i + oy) * cw + ox;
                                    for(int tx_i = x_start; tx_i < x_end; tx_i += sample_stride) {
                                        if( t_imask[tro + tx_i] != 0 && c_imask[cro + tx_i] != 0 ) {
                                            sum_tl += t_lum[tro + tx_i];
                                            sum_cl += c_lum[cro + tx_i];
                                            sum_gdiff += Math.abs(t_grad[tro + tx_i] - c_grad[cro + tx_i]);
                                            cnt++;
                                        }
                                    }
                                }
                                if( cnt < 30 )
                                    continue;

                                int mean_diff = (int) ((sum_cl - sum_tl) / cnt);
                                long sum_ldiff = 0;
                                for(int ty_i = y_start; ty_i < y_end; ty_i += sample_stride) {
                                    int tro = ty_i * tw;
                                    int cro = (ty_i + oy) * cw + ox;
                                    for(int tx_i = x_start; tx_i < x_end; tx_i += sample_stride) {
                                        if( t_imask[tro + tx_i] != 0 && c_imask[cro + tx_i] != 0 ) {
                                            sum_ldiff += Math.abs((t_lum[tro + tx_i] + mean_diff) - c_lum[cro + tx_i]);
                                        }
                                    }
                                }

                                // Weight Sobel edge alignment 2.5x stronger than raw luminance so lines & objects lock tightly!
                                float reg = 0.04f * (Math.abs(ox - prior_off_x) + Math.abs(oy - prior_off_y));
                                float cost = ((sum_ldiff + 2.5f * sum_gdiff) / (float) cnt) + reg;
                                if( cost < best_coarse_cost ) {
                                    best_coarse_cost = cost;
                                    best_off_x = ox;
                                    best_off_y = oy;
                                }
                            }
                        }
                    }

                    if( best_coarse_cost < Float.MAX_VALUE ) {
                        sim_tx = (c_win_x0 + best_off_x * DS) - base_px0;
                        sim_ty = (c_win_y0 + best_off_y * DS) - base_py0;

                        // 3. Multi-Patch High-Gradient Feature Extraction across an 8x8 zone grid in the overlap
                        final int ZONES = 8;
                        final int PATCH_R = 5; // 11x11 patch at 1/DS scale (~50x50 full-res pixels)
                        final int LOCAL_RAD = Math.max(5, (int) Math.round(Math.toRadians(2.0) * f_pano / DS));

                        float [] anc_tx = new float[ZONES * ZONES];
                        float [] anc_ty = new float[ZONES * ZONES];
                        float [] anc_cx = new float[ZONES * ZONES];
                        float [] anc_cy = new float[ZONES * ZONES];
                        int n_anc = 0;

                        for(int zy = 0; zy < ZONES; zy++) {
                            int ty0 = Math.max(PATCH_R + 1, (th * zy) / ZONES);
                            int ty1 = Math.min(th - PATCH_R - 2, (th * (zy + 1)) / ZONES);
                            for(int zx = 0; zx < ZONES; zx++) {
                                int tx0 = Math.max(PATCH_R + 1, (tw * zx) / ZONES);
                                int tx1 = Math.min(tw - PATCH_R - 2, (tw * (zx + 1)) / ZONES);
                                if( tx1 <= tx0 || ty1 <= ty0 ) continue;

                                // Pick strongest edge keypoint inside zone (zx, zy) that overlaps canvas
                                int best_kx = -1, best_ky = -1, best_g = 14; // minimum gradient threshold skips blank sky
                                for(int ky = ty0; ky <= ty1; ky += 2) {
                                    int cy_est = ky + best_off_y;
                                    if( cy_est < PATCH_R + 1 || cy_est >= ch - PATCH_R - 1 ) continue;
                                    for(int kx = tx0; kx <= tx1; kx += 2) {
                                        int cx_est = kx + best_off_x;
                                        if( cx_est < PATCH_R + 1 || cx_est >= cw - PATCH_R - 1 ) continue;
                                        if( t_imask[ky * tw + kx] != 0 && c_imask[cy_est * cw + cx_est] != 0 ) {
                                            // Local 3x3 gradient energy
                                            int ge = t_grad[ky * tw + kx] * 2 +
                                                     t_grad[ky * tw + kx - 1] + t_grad[ky * tw + kx + 1] +
                                                     t_grad[(ky - 1) * tw + kx] + t_grad[(ky + 1) * tw + kx];
                                            if( ge > best_g ) {
                                                best_g = ge;
                                                best_kx = kx;
                                                best_ky = ky;
                                            }
                                        }
                                    }
                                }
                                if( best_kx < 0 ) continue;

                                // Verify full 11x11 template patch is valid in tile
                                int t_mean = 0;
                                boolean patch_ok = true;
                                for(int py_p = -PATCH_R; py_p <= PATCH_R && patch_ok; py_p++) {
                                    int ro = (best_ky + py_p) * tw + best_kx;
                                    for(int px_p = -PATCH_R; px_p <= PATCH_R; px_p++) {
                                        if( t_imask[ro + px_p] == 0 ) {
                                            patch_ok = false;
                                            break;
                                        }
                                        t_mean += t_lum[ro + px_p];
                                    }
                                }
                                if( !patch_ok ) continue;
                                int patch_area = (2 * PATCH_R + 1) * (2 * PATCH_R + 1);
                                t_mean /= patch_area;

                                // Search +/- LOCAL_RAD around (best_kx + best_off_x, best_ky + best_off_y)
                                int pred_cx = best_kx + best_off_x;
                                int pred_cy = best_ky + best_off_y;
                                int match_cx = pred_cx, match_cy = pred_cy;
                                float best_p_cost = Float.MAX_VALUE;

                                for(int dy = -LOCAL_RAD; dy <= LOCAL_RAD; dy++) {
                                    int cy_cand = pred_cy + dy;
                                    if( cy_cand < PATCH_R + 1 || cy_cand >= ch - PATCH_R - 1 ) continue;
                                    for(int dx = -LOCAL_RAD; dx <= LOCAL_RAD; dx++) {
                                        int cx_cand = pred_cx + dx;
                                        if( cx_cand < PATCH_R + 1 || cx_cand >= cw - PATCH_R - 1 ) continue;
                                        if( c_imask[cy_cand * cw + cx_cand] == 0 ||
                                            c_imask[(cy_cand - PATCH_R) * cw + cx_cand - PATCH_R] == 0 ||
                                            c_imask[(cy_cand - PATCH_R) * cw + cx_cand + PATCH_R] == 0 ||
                                            c_imask[(cy_cand + PATCH_R) * cw + cx_cand - PATCH_R] == 0 ||
                                            c_imask[(cy_cand + PATCH_R) * cw + cx_cand + PATCH_R] == 0 ) {
                                            continue;
                                        }

                                        int c_mean = 0;
                                        for(int py_p = -PATCH_R; py_p <= PATCH_R; py_p++) {
                                            int cro = (cy_cand + py_p) * cw + cx_cand;
                                            for(int px_p = -PATCH_R; px_p <= PATCH_R; px_p++) {
                                                c_mean += c_lum[cro + px_p];
                                            }
                                        }
                                        c_mean /= patch_area;
                                        int m_off = c_mean - t_mean;

                                        int err = 0;
                                        for(int py_p = -PATCH_R; py_p <= PATCH_R; py_p++) {
                                            int tro = (best_ky + py_p) * tw + best_kx;
                                            int cro = (cy_cand + py_p) * cw + cx_cand;
                                            for(int px_p = -PATCH_R; px_p <= PATCH_R; px_p++) {
                                                err += Math.abs((t_lum[tro + px_p] + m_off) - c_lum[cro + px_p])
                                                     + 2 * Math.abs(t_grad[tro + px_p] - c_grad[cro + px_p]);
                                            }
                                        }
                                        // Gentle quadratic prior prevents sliding along 1D straight lines (aperture effect)
                                        float p_cost = (err / (float) patch_area) + 0.08f * (dx * dx + dy * dy);
                                        if( p_cost < best_p_cost ) {
                                            best_p_cost = p_cost;
                                            match_cx = cx_cand;
                                            match_cy = cy_cand;
                                        }
                                    }
                                }

                                if( best_p_cost < 55.0f ) {
                                    // Full-resolution (1px) local refinement in +/- DS window
                                    int full_tx = base_px0 + best_kx * DS + DS / 2;
                                    int full_ty = base_py0 + best_ky * DS + DS / 2;
                                    int est_full_cx = c_win_x0 + match_cx * DS + DS / 2;
                                    int est_full_cy = c_win_y0 + match_cy * DS + DS / 2;
                                    int best_fcx = est_full_cx;
                                    int best_fcy = est_full_cy;

                                    if( DS > 1 ) {
                                        final int FR = Math.max(6, DS);
                                        final int f_step = Math.max(2, (2 * FR) / 6);
                                        int max_samples = ((2 * FR) / f_step + 2) * ((2 * FR) / f_step + 2);
                                        int [] ft_patch = new int[max_samples];
                                        int ft_sum = 0;
                                        boolean ft_ok = true;
                                        int k_idx = 0;
                                        for(int fy = -FR; fy <= FR && ft_ok; fy += f_step) {
                                            for(int fx = -FR; fx <= FR; fx += f_step) {
                                                int l = sampleProjectedTileLum(tile_pixels, bitmap_width, bitmap_height, half_bw, half_bh,
                                                        f_cam_f, R, sin_yaw_tab, cos_yaw_tab, sin_pitch_tab, cos_pitch_tab,
                                                        panorama_width, panorama_height, full_tx + fx, full_ty + fy, 2);
                                                if( l < 0 ) {
                                                    ft_ok = false;
                                                    break;
                                                }
                                                ft_patch[k_idx++] = l;
                                                ft_sum += l;
                                            }
                                        }
                                        if( ft_ok && k_idx > 0 ) {
                                            int ft_mean = ft_sum / k_idx;
                                            float best_f_err = Float.MAX_VALUE;
                                            int f_rad = DS + 1;
                                            for(int fdy = -f_rad; fdy <= f_rad; fdy++) {
                                                for(int fdx = -f_rad; fdx <= f_rad; fdx++) {
                                                    int ccx = est_full_cx + fdx;
                                                    int ccy = est_full_cy + fdy;
                                                    if( ccx - FR < 0 || ccx + FR >= panorama_width || ccy - FR < 0 || ccy + FR >= panorama_height )
                                                        continue;
                                                    int fc_sum = 0;
                                                    int m_i = 0;
                                                    boolean fc_ok = true;
                                                    for(int fy = -FR; fy <= FR && fc_ok; fy += f_step) {
                                                        int sy_row = ccy + fy;
                                                        IntBuffer f_slab = accum_slabs[sy_row / rows_per_slab];
                                                        int roff = (sy_row % rows_per_slab) * panorama_width + ccx;
                                                        for(int fx = -FR; fx <= FR; fx += f_step) {
                                                            int pk = f_slab.get(roff + fx);
                                                            if( (pk & 0xFF000000) == 0 ) {
                                                                fc_ok = false;
                                                                break;
                                                            }
                                                            int r = (pk >>> 16) & 0xFF;
                                                            int g = (pk >>> 8) & 0xFF;
                                                            int b = pk & 0xFF;
                                                            fc_sum += (r * 77 + g * 150 + b * 29) >> 8;
                                                            m_i++;
                                                        }
                                                    }
                                                    if( !fc_ok || m_i != k_idx ) continue;
                                                    int m_delta = (fc_sum / k_idx) - ft_mean;
                                                    int sad = 0;
                                                    m_i = 0;
                                                    for(int fy = -FR; fy <= FR; fy += f_step) {
                                                        int sy_row = ccy + fy;
                                                        IntBuffer f_slab = accum_slabs[sy_row / rows_per_slab];
                                                        int roff = (sy_row % rows_per_slab) * panorama_width + ccx;
                                                        for(int fx = -FR; fx <= FR; fx += f_step) {
                                                            int pk = f_slab.get(roff + fx);
                                                            int r = (pk >>> 16) & 0xFF;
                                                            int g = (pk >>> 8) & 0xFF;
                                                            int b = pk & 0xFF;
                                                            int cl = (r * 77 + g * 150 + b * 29) >> 8;
                                                            sad += Math.abs((ft_patch[m_i++] + m_delta) - cl);
                                                        }
                                                    }
                                                    float f_cost = (sad / (float) k_idx) + 0.05f * (fdx * fdx + fdy * fdy);
                                                    if( f_cost < best_f_err ) {
                                                        best_f_err = f_cost;
                                                        best_fcx = ccx;
                                                        best_fcy = ccy;
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    anc_tx[n_anc] = full_tx;
                                    anc_ty[n_anc] = full_ty;
                                    anc_cx[n_anc] = best_fcx;
                                    anc_cy[n_anc] = best_fcy;
                                    n_anc++;
                                }
                            }
                        }

                        // 4. RANSAC 4-DOF Similarity Fit (absorbs yaw, pitch, roll tilt & Android camera FOV focal-length error!)
                        boolean [] inlier_flags = new boolean[n_anc];
                        int best_inliers = 0;
                        float inlier_thresh = Math.max(4.5f, 0.0045f * (float) f_pano);
                        float inlier_thresh_sq = inlier_thresh * inlier_thresh;
                        float min_pair_dist_sq = Math.max(16.0f * 16.0f, (0.06f * (float) f_pano) * (0.06f * (float) f_pano));

                        if( n_anc >= 3 ) {
                            // Also evaluate pure-translation hypotheses from single anchors
                            for(int a = 0; a < n_anc; a++) {
                                float h_tx = anc_cx[a] - anc_tx[a];
                                float h_ty = anc_cy[a] - anc_ty[a];
                                int cnt = 0;
                                for(int k = 0; k < n_anc; k++) {
                                    float ex = (anc_tx[k] + h_tx) - anc_cx[k];
                                    float ey = (anc_ty[k] + h_ty) - anc_cy[k];
                                    if( ex * ex + ey * ey <= inlier_thresh_sq ) cnt++;
                                }
                                if( cnt > best_inliers ) {
                                    best_inliers = cnt;
                                    sim_a = 1.0f;
                                    sim_b = 0.0f;
                                    sim_tx = h_tx;
                                    sim_ty = h_ty;
                                }
                            }

                            // Evaluate 2-point 4-DOF similarity hypotheses (translation + roll + FOV scale)
                            for(int a = 0; a < n_anc; a++) {
                                for(int b = a + 1; b < n_anc; b++) {
                                    float dtx = anc_tx[b] - anc_tx[a];
                                    float dty = anc_ty[b] - anc_ty[a];
                                    float dt_sq = dtx * dtx + dty * dty;
                                    if( dt_sq < min_pair_dist_sq ) continue;

                                    float dcx = anc_cx[b] - anc_cx[a];
                                    float dcy = anc_cy[b] - anc_cy[a];
                                    float h_a = (dtx * dcx + dty * dcy) / dt_sq;
                                    float h_b = (dtx * dcy - dty * dcx) / dt_sq;

                                    float scale = (float) Math.sqrt(h_a * h_a + h_b * h_b);
                                    float rot_rad = (float) Math.atan2(h_b, h_a);
                                    if( scale < 0.93f || scale > 1.07f || Math.abs(rot_rad) > Math.toRadians(9.0) )
                                        continue;

                                    float ax0 = anc_tx[a] - uc_0;
                                    float ay0 = anc_ty[a] - vc_0;
                                    float h_tx = (anc_cx[a] - uc_0) - (h_a * ax0 - h_b * ay0);
                                    float h_ty = (anc_cy[a] - vc_0) - (h_b * ax0 + h_a * ay0);

                                    int cnt = 0;
                                    for(int k = 0; k < n_anc; k++) {
                                        float kx = anc_tx[k] - uc_0;
                                        float ky = anc_ty[k] - vc_0;
                                        float px_p = uc_0 + h_a * kx - h_b * ky + h_tx;
                                        float py_p = vc_0 + h_b * kx + h_a * ky + h_ty;
                                        float ex = px_p - anc_cx[k];
                                        float ey = py_p - anc_cy[k];
                                        if( ex * ex + ey * ey <= inlier_thresh_sq ) cnt++;
                                    }
                                    // Require similarity model to beat pure translation by >= 2 inliers (avoids overfitting collinear points)
                                    if( cnt > best_inliers + 1 && cnt >= 4 ) {
                                        best_inliers = cnt;
                                        sim_a = h_a;
                                        sim_b = h_b;
                                        sim_tx = h_tx;
                                        sim_ty = h_ty;
                                    }
                                }
                            }

                            // Least-squares Procrustes refit over all inliers
                            if( best_inliers >= 2 ) {
                                float mean_tx = 0, mean_ty = 0, mean_cx = 0, mean_cy = 0;
                                int inl_cnt = 0;
                                for(int k = 0; k < n_anc; k++) {
                                    float kx = anc_tx[k] - uc_0;
                                    float ky = anc_ty[k] - vc_0;
                                    float px_p = uc_0 + sim_a * kx - sim_b * ky + sim_tx;
                                    float py_p = vc_0 + sim_b * kx + sim_a * ky + sim_ty;
                                    float ex = px_p - anc_cx[k];
                                    float ey = py_p - anc_cy[k];
                                    if( ex * ex + ey * ey <= inlier_thresh_sq ) {
                                        inlier_flags[k] = true;
                                        mean_tx += kx;
                                        mean_ty += ky;
                                        mean_cx += (anc_cx[k] - uc_0);
                                        mean_cy += (anc_cy[k] - vc_0);
                                        inl_cnt++;
                                    }
                                }

                                if( inl_cnt >= 4 ) {
                                    mean_tx /= inl_cnt;
                                    mean_ty /= inl_cnt;
                                    mean_cx /= inl_cnt;
                                    mean_cy /= inl_cnt;
                                    float s_tt = 0, num_a = 0, num_b = 0;
                                    for(int k = 0; k < n_anc; k++) {
                                        if( !inlier_flags[k] ) continue;
                                        float ptx = (anc_tx[k] - uc_0) - mean_tx;
                                        float pty = (anc_ty[k] - vc_0) - mean_ty;
                                        float pcx = (anc_cx[k] - uc_0) - mean_cx;
                                        float pcy = (anc_cy[k] - vc_0) - mean_cy;
                                        s_tt += ptx * ptx + pty * pty;
                                        num_a += ptx * pcx + pty * pcy;
                                        num_b += ptx * pcy - pty * pcx;
                                    }
                                    if( s_tt > min_pair_dist_sq ) {
                                        float ref_a = num_a / s_tt;
                                        float ref_b = num_b / s_tt;
                                        float sc = (float) Math.sqrt(ref_a * ref_a + ref_b * ref_b);
                                        float ang = (float) Math.atan2(ref_b, ref_a);
                                        if( sc >= 0.93f && sc <= 1.07f && Math.abs(ang) <= Math.toRadians(9.0) ) {
                                            sim_a = ref_a;
                                            sim_b = ref_b;
                                        }
                                    }
                                    sim_tx = mean_cx - (sim_a * mean_tx - sim_b * mean_ty);
                                    sim_ty = mean_cy - (sim_b * mean_tx + sim_a * mean_ty);
                                }
                                else if( inl_cnt >= 2 ) {
                                    sim_a = 1.0f;
                                    sim_b = 0.0f;
                                    sim_tx = (mean_cx - mean_tx) / inl_cnt;
                                    sim_ty = (mean_cy - mean_ty) / inl_cnt;
                                }

                                // 5. Build smooth 9x9 Elastic Residual Mesh from inlier residuals to absorb handheld parallax & lens distortion!
                                if( inl_cnt >= 3 ) {
                                    float det = sim_a * sim_a + sim_b * sim_b;
                                    float inv_a = sim_a / det;
                                    float inv_b = sim_b / det;
                                    float max_res = Math.max(6.0f, 0.008f * (float) f_pano);

                                    float [] inl_cx = new float[inl_cnt];
                                    float [] inl_cy = new float[inl_cnt];
                                    float [] inl_rx = new float[inl_cnt];
                                    float [] inl_ry = new float[inl_cnt];
                                    int idx_i = 0;
                                    for(int k = 0; k < n_anc; k++) {
                                        if( !inlier_flags[k] ) continue;
                                        float rx = anc_cx[k] - uc_0 - sim_tx;
                                        float ry = anc_cy[k] - vc_0 - sim_ty;
                                        float pred_src_x = uc_0 + inv_a * rx + inv_b * ry;
                                        float pred_src_y = vc_0 - inv_b * rx + inv_a * ry;
                                        float res_x = Math.max(-max_res, Math.min(max_res, anc_tx[k] - pred_src_x));
                                        float res_y = Math.max(-max_res, Math.min(max_res, anc_ty[k] - pred_src_y));
                                        inl_cx[idx_i] = anc_cx[k];
                                        inl_cy[idx_i] = anc_cy[k];
                                        inl_rx[idx_i] = res_x;
                                        inl_ry[idx_i] = res_y;
                                        idx_i++;
                                    }

                                    int m_px0 = Math.max(0, base_px0 + Math.round(sim_tx) - 32);
                                    int m_px1 = Math.min(panorama_width - 1, base_px1 + Math.round(sim_tx) + 32);
                                    int m_py0 = Math.max(0, base_py0 + Math.round(sim_ty) - 32);
                                    int m_py1 = Math.min(panorama_height - 1, base_py1 + Math.round(sim_ty) + 32);
                                    float sigma_sq = Math.max(20.0f * 20.0f, (0.08f * (float) f_pano) * (0.08f * (float) f_pano));
                                    float prior_w = 0.35f / sigma_sq; // smoothly decays parallax warp to 0 outside overlap region

                                    for(int my = 0; my < MESH_N; my++) {
                                        float gy = m_py0 + (m_py1 - m_py0) * (my / (float) (MESH_N - 1));
                                        for(int mx = 0; mx < MESH_N; mx++) {
                                            float gx = m_px0 + (m_px1 - m_px0) * (mx / (float) (MESH_N - 1));
                                            float w_sum = prior_w;
                                            float rx_sum = 0.0f;
                                            float ry_sum = 0.0f;
                                            for(int k = 0; k < inl_cnt; k++) {
                                                float dx = gx - inl_cx[k];
                                                float dy = gy - inl_cy[k];
                                                float w = 1.0f / (dx * dx + dy * dy + sigma_sq);
                                                w_sum += w;
                                                rx_sum += w * inl_rx[k];
                                                ry_sum += w * inl_ry[k];
                                            }
                                            mesh_dx[my * MESH_N + mx] = rx_sum / w_sum;
                                            mesh_dy[my * MESH_N + mx] = ry_sum / w_sum;
                                        }
                                    }
                                    has_mesh = true;
                                }
                            }
                        }
                    }
                }
            }

            // Update drift tracking for subsequent tiles in the grid
            prev_tx = sim_tx;
            prev_ty = sim_ty;
            col_last_tx[grid_c] = sim_tx;
            col_last_ty[grid_c] = sim_ty;
            col_has_prev[grid_c] = true;

            // Compute aligned destination bounding box on spherical canvas
            final float det = sim_a * sim_a + sim_b * sim_b;
            final float inv_a = sim_a / det;
            final float inv_b = sim_b / det;
            final float uc_aligned = uc_0 + sim_tx;
            final float vc_aligned = vc_0 + sim_ty;

            int margin_expand = Math.max(32, (int) Math.ceil(0.08 * Math.max(base_px1 - base_px0, base_py1 - base_py0)));
            int px0 = Math.max(0, base_px0 + Math.round(sim_tx) - margin_expand);
            int px1 = Math.min(panorama_width - 1, base_px1 + Math.round(sim_tx) + margin_expand);
            int py0 = Math.max(0, base_py0 + Math.round(sim_ty) - margin_expand);
            int py1 = Math.min(panorama_height - 1, base_py1 + Math.round(sim_ty) + margin_expand);

            int mesh_px0 = Math.max(0, base_px0 + Math.round(sim_tx) - 32);
            int mesh_px1 = Math.min(panorama_width - 1, base_px1 + Math.round(sim_tx) + 32);
            int mesh_py0 = Math.max(0, base_py0 + Math.round(sim_ty) - 32);
            int mesh_py1 = Math.min(panorama_height - 1, base_py1 + Math.round(sim_ty) + 32);
            float inv_mesh_w = (mesh_px1 > mesh_px0) ? ((MESH_N - 1.0f) / (mesh_px1 - mesh_px0)) : 0.0f;
            float inv_mesh_h = (mesh_py1 > mesh_py0) ? ((MESH_N - 1.0f) / (mesh_py1 - mesh_py0)) : 0.0f;

            // 6. Compute RGB exposure & white-balance gains over aligned overlap
            if( i > 0 && px1 > px0 && py1 > py0 ) {
                long sr_t = 0, sg_t = 0, sb_t = 0;
                long sr_c = 0, sg_c = 0, sb_c = 0;
                int g_cnt = 0;
                int step_y = Math.max(1, (py1 - py0) / 32);
                int step_x = Math.max(1, (px1 - px0) / 32);
                for(int py = py0; py <= py1; py += step_y) {
                    IntBuffer g_slab = accum_slabs[py / rows_per_slab];
                    int roff = (py % rows_per_slab) * panorama_width;
                    for(int px = px0; px <= px1; px += step_x) {
                        int pk = g_slab.get(roff + px);
                        if( (pk & 0xFF000000) == 0 ) continue;

                        float rx = px - uc_aligned;
                        float ry = py - vc_aligned;
                        int spx = Math.round(uc_0 + inv_a * rx + inv_b * ry);
                        int spy = Math.round(vc_0 - inv_b * rx + inv_a * ry);
                        if( spx < 0 || spx >= panorama_width || spy < 0 || spy >= panorama_height ) continue;

                        float sp = sin_pitch_tab[spy];
                        float cp = cos_pitch_tab[spy];
                        float vwx = sin_yaw_tab[spx] * cp;
                        float vwz = -cos_yaw_tab[spx] * cp;
                        float vlz = R[2] * vwx + R[5] * sp + R[8] * vwz;
                        if( vlz >= -1.0e-3f ) continue;
                        float iz = -f_cam_f / vlz;
                        int bx = Math.round(half_bw + (R[0] * vwx + R[3] * sp + R[6] * vwz) * iz);
                        int by = Math.round(half_bh - (R[1] * vwx + R[4] * sp + R[7] * vwz) * iz);
                        if( bx >= 8 && bx < bitmap_width - 8 && by >= 8 && by < bitmap_height - 8 ) {
                            int tc = tile_pixels.get(by * bitmap_width + bx);
                            sr_t += (tc >> 16) & 0xFF;
                            sg_t += (tc >> 8) & 0xFF;
                            sb_t += tc & 0xFF;
                            sr_c += (pk >>> 16) & 0xFF;
                            sg_c += (pk >>> 8) & 0xFF;
                            sb_c += pk & 0xFF;
                            g_cnt++;
                        }
                    }
                }
                if( g_cnt >= 25 && sg_t > g_cnt * 6L ) {
                    float raw_g = Math.max(0.75f, Math.min(1.33f, (float) sg_c / (float) sg_t));
                    float raw_r = (sr_t > g_cnt * 6L) ? ((float) sr_c / (float) sr_t) : raw_g;
                    float raw_b = (sb_t > g_cnt * 6L) ? ((float) sb_c / (float) sb_t) : raw_g;
                    // Keep white-balance ratios tightly coupled (+/- 6%) to green gain to prevent color casts
                    raw_r = Math.max(raw_g * 0.94f, Math.min(raw_g * 1.06f, raw_r));
                    raw_b = Math.max(raw_g * 0.94f, Math.min(raw_g * 1.06f, raw_b));
                    gain_g = 1.0f + 0.80f * (raw_g - 1.0f);
                    gain_r = 1.0f + 0.80f * (raw_r - 1.0f);
                    gain_b = 1.0f + 0.80f * (raw_b - 1.0f);
                }
            }

            // 7. Multi-Core Render Tile i using Voronoi Nearest-Center Ownership + 4x4 Catmull-Rom Bicubic Sharp Resampling
            final int max_bx = bitmap_width - 2;
            final int max_by = bitmap_height - 2;
            final int bicubic_max_ix = bitmap_width - 3;
            final int bicubic_max_iy = bitmap_height - 3;
            final int gain_r_fp = Math.round(gain_r * 256.0f);
            final int gain_g_fp = Math.round(gain_g * 256.0f);
            final int gain_b_fp = Math.round(gain_b * 256.0f);
            final boolean apply_gain = (gain_r_fp != 256 || gain_g_fp != 256 || gain_b_fp != 256);

            final float r0 = R[0], r1 = R[1], r2 = R[2];
            final float r3 = R[3], r4 = R[4], r5 = R[5];
            final float r6 = R[6], r7 = R[7], r8 = R[8];
            final float inv_seam_2hw = 1.0f / (2.0f * seam_half_width);
            final float inv_edge_feather = 1.0f / edge_feather_px;

            final boolean f_has_mesh = has_mesh;
            final float [] f_mesh_dx = mesh_dx;
            final float [] f_mesh_dy = mesh_dy;
            final int f_px0 = px0, f_px1 = px1;
            final int f_mesh_px0 = mesh_px0, f_mesh_py0 = mesh_py0;
            final float f_inv_mesh_w = inv_mesh_w, f_inv_mesh_h = inv_mesh_h;
            final IntBuffer f_tile_pixels = tile_pixels;
            final float [] f_sin_yaw = sin_yaw_tab;
            final float [] f_cos_yaw = cos_yaw_tab;
            final float [] f_sin_pitch = sin_pitch_tab;
            final float [] f_cos_pitch = cos_pitch_tab;

            int total_rows = py1 - py0 + 1;
            int n_threads = (total_rows >= 64) ? Math.min(8, Math.max(1, Runtime.getRuntime().availableProcessors())) : 1;
            Thread [] workers = (n_threads > 1) ? new Thread[n_threads - 1] : null;
            final int chunk_rows = (total_rows + n_threads - 1) / n_threads;

            final int row_w = f_px1 - f_px0 + 1;
            final float fast_skip_thresh = -(seam_half_width + q_to_dist);

            for(int t_id = 0; t_id < n_threads; t_id++) {
                final int y_start = py0 + t_id * chunk_rows;
                final int y_end = Math.min(py1, y_start + chunk_rows - 1);
                if( y_start > y_end || row_w <= 0 ) continue;

                Runnable slice_task = () -> {
                    final int [] lut = BICUBIC_LUT;
                    final int [] canvas_row = new int[row_w];
                    int cur_slab_idx = -1;
                    IntBuffer worker_slab = null;

                    for(int py = y_start; py <= y_end; py++) {
                        float ry = py - vc_aligned;
                        int slab_idx = py / rows_per_slab;
                        if( slab_idx != cur_slab_idx ) {
                            worker_slab = accum_slabs[slab_idx].duplicate();
                            cur_slab_idx = slab_idx;
                        }
                        int row_start = (py % rows_per_slab) * panorama_width + f_px0;
                        worker_slab.position(row_start);
                        worker_slab.get(canvas_row, 0, row_w);
                        boolean row_dirty = false;

                        int my_0 = 0;
                        float my_frac = 0.0f;
                        if( f_has_mesh ) {
                            float my_f = Math.max(0.0f, Math.min(MESH_N - 1.001f, (py - f_mesh_py0) * f_inv_mesh_h));
                            my_0 = (int) my_f;
                            my_frac = my_f - my_0;
                        }

                        for(int rx_idx = 0; rx_idx < row_w; rx_idx++) {
                            int px = f_px0 + rx_idx;
                            float rx = px - uc_aligned;
                            float dist_new_f = (float) Math.sqrt(rx * rx + ry * ry);

                            int pk = canvas_row[rx_idx];
                            int q_old = pk >>> 24;
                            float dist_old_f = 0.0f;
                            if( q_old != 0 ) {
                                dist_old_f = (q_old - 1) * q_to_dist;
                                // Fast Voronoi skip: pixel belongs deeply to an already-placed closer tile!
                                if( dist_old_f - dist_new_f <= fast_skip_thresh ) {
                                    continue;
                                }
                            }

                            float src_px = uc_0 + inv_a * rx + inv_b * ry;
                            float src_py = vc_0 - inv_b * rx + inv_a * ry;

                            if( f_has_mesh ) {
                                float mx_f = Math.max(0.0f, Math.min(MESH_N - 1.001f, (px - f_mesh_px0) * f_inv_mesh_w));
                                int mx_0 = (int) mx_f;
                                float mx_frac = mx_f - mx_0;
                                int m_idx = my_0 * MESH_N + mx_0;
                                float imx = 1.0f - mx_frac;
                                float imy = 1.0f - my_frac;
                                float cdx = (f_mesh_dx[m_idx] * imx + f_mesh_dx[m_idx + 1] * mx_frac) * imy +
                                            (f_mesh_dx[m_idx + MESH_N] * imx + f_mesh_dx[m_idx + MESH_N + 1] * mx_frac) * my_frac;
                                float cdy = (f_mesh_dy[m_idx] * imx + f_mesh_dy[m_idx + 1] * mx_frac) * imy +
                                            (f_mesh_dy[m_idx + MESH_N] * imx + f_mesh_dy[m_idx + MESH_N + 1] * mx_frac) * my_frac;
                                src_px += cdx;
                                src_py += cdy;
                            }

                            if( src_px < 0.0f || src_px >= (float) panorama_width || src_py < 0.0f || src_py >= (float) panorama_height )
                                continue;

                            // Sub-pixel linear interpolation on precomputed yaw/pitch trig tables
                            int isx = Math.min((int) src_px, panorama_width - 1);
                            float fsx = src_px - isx;
                            float sy = f_sin_yaw[isx] + fsx * (f_sin_yaw[isx + 1] - f_sin_yaw[isx]);
                            float cy = f_cos_yaw[isx] + fsx * (f_cos_yaw[isx + 1] - f_cos_yaw[isx]);

                            int isy = Math.min((int) src_py, panorama_height - 1);
                            float fsy = src_py - isy;
                            float sp = f_sin_pitch[isy] + fsy * (f_sin_pitch[isy + 1] - f_sin_pitch[isy]);
                            float cp = f_cos_pitch[isy] + fsy * (f_cos_pitch[isy + 1] - f_cos_pitch[isy]);

                            float vwx = sy * cp;
                            float vwz = -cy * cp;

                            float vlz = r2 * vwx + r5 * sp + r8 * vwz;
                            if( vlz >= -1.0e-4f )
                                continue;

                            float inv_z = -f_cam_f / vlz;
                            float bx = half_bw + (r0 * vwx + r3 * sp + r6 * vwz) * inv_z;
                            float by = half_bh - (r1 * vwx + r4 * sp + r7 * vwz) * inv_z;

                            if( bx < 0.0f || bx > max_bx || by < 0.0f || by > max_by )
                                continue;

                            int ix = (int) bx;
                            int iy = (int) by;
                            int fx = (int) ((bx - ix) * 256.0f);
                            int fy = (int) ((by - iy) * 256.0f);

                            int cr, cg, cb;
                            if( ix >= 1 && ix <= bicubic_max_ix && iy >= 1 && iy <= bicubic_max_iy ) {
                                // 4x4 Catmull-Rom Bicubic sharp spline resampling (preserves crisp micro-contrast at 100-400MP!)
                                int lx = fx << 2;
                                int wx0 = lut[lx], wx1 = lut[lx + 1], wx2 = lut[lx + 2], wx3 = lut[lx + 3];
                                int ly = fy << 2;
                                int wy0 = lut[ly], wy1 = lut[ly + 1], wy2 = lut[ly + 2], wy3 = lut[ly + 3];

                                int acc_r = 0, acc_g = 0, acc_b = 0;
                                int row_base = (iy - 1) * bitmap_width + (ix - 1);
                                for(int ky = 0; ky < 4; ky++) {
                                    int wy = (ky == 0) ? wy0 : ((ky == 1) ? wy1 : ((ky == 2) ? wy2 : wy3));
                                    int c0 = f_tile_pixels.get(row_base);
                                    int c1 = f_tile_pixels.get(row_base + 1);
                                    int c2 = f_tile_pixels.get(row_base + 2);
                                    int c3 = f_tile_pixels.get(row_base + 3);
                                    int hr = ((c0 >> 16) & 0xFF) * wx0 + ((c1 >> 16) & 0xFF) * wx1 +
                                             ((c2 >> 16) & 0xFF) * wx2 + ((c3 >> 16) & 0xFF) * wx3;
                                    int hg = ((c0 >> 8) & 0xFF) * wx0 + ((c1 >> 8) & 0xFF) * wx1 +
                                             ((c2 >> 8) & 0xFF) * wx2 + ((c3 >> 8) & 0xFF) * wx3;
                                    int hb = (c0 & 0xFF) * wx0 + (c1 & 0xFF) * wx1 +
                                             (c2 & 0xFF) * wx2 + (c3 & 0xFF) * wx3;
                                    acc_r += hr * wy;
                                    acc_g += hg * wy;
                                    acc_b += hb * wy;
                                    row_base += bitmap_width;
                                }
                                cr = Math.max(0, Math.min(255, (acc_r + (1 << 19)) >> 20));
                                cg = Math.max(0, Math.min(255, (acc_g + (1 << 19)) >> 20));
                                cb = Math.max(0, Math.min(255, (acc_b + (1 << 19)) >> 20));
                            }
                            else {
                                // 1-px tile perimeter fallback: 2x2 bilinear
                                int ifx = 256 - fx;
                                int ify = 256 - fy;
                                int p_idx = iy * bitmap_width + ix;
                                int c00 = f_tile_pixels.get(p_idx);
                                int c10 = f_tile_pixels.get(p_idx + 1);
                                int c01 = f_tile_pixels.get(p_idx + bitmap_width);
                                int c11 = f_tile_pixels.get(p_idx + bitmap_width + 1);
                                int w00 = ifx * ify, w10 = fx * ify, w01 = ifx * fy, w11 = fx * fy;
                                cr = (((c00 >> 16) & 0xFF) * w00 + ((c10 >> 16) & 0xFF) * w10 +
                                      ((c01 >> 16) & 0xFF) * w01 + ((c11 >> 16) & 0xFF) * w11) >> 16;
                                cg = (((c00 >> 8) & 0xFF) * w00 + ((c10 >> 8) & 0xFF) * w10 +
                                      ((c01 >> 8) & 0xFF) * w01 + ((c11 >> 8) & 0xFF) * w11) >> 16;
                                cb = ((c00 & 0xFF) * w00 + (c10 & 0xFF) * w10 +
                                      (c01 & 0xFF) * w01 + (c11 & 0xFF) * w11) >> 16;
                            }

                            if( apply_gain ) {
                                cr = Math.min(255, (cr * gain_r_fp) >> 8);
                                cg = Math.min(255, (cg * gain_g_fp) >> 8);
                                cb = Math.min(255, (cb * gain_b_fp) >> 8);
                            }

                            if( q_old == 0 ) {
                                int q_new = encodeVoronoiDistQ(dist_new_f, dist_to_q, px, py);
                                canvas_row[rx_idx] = (q_new << 24) | (cr << 16) | (cg << 8) | cb;
                                row_dirty = true;
                            }
                            else {
                                float delta = dist_old_f - dist_new_f;
                                if( delta <= -seam_half_width ) continue;
                                float edge_dist = Math.min(Math.min(bx, max_bx - bx), Math.min(by, max_by - by));
                                float edge_guard = (edge_dist < edge_feather_px) ? (edge_dist * inv_edge_feather) : 1.0f;

                                if( delta >= seam_half_width && edge_guard >= 0.999f ) {
                                    int q_new = encodeVoronoiDistQ(dist_new_f, dist_to_q, px, py);
                                    canvas_row[rx_idx] = (q_new << 24) | (cr << 16) | (cg << 8) | cb;
                                    row_dirty = true;
                                }
                                else {
                                    int r_old = (pk >>> 16) & 0xFF;
                                    int g_old = (pk >>> 8) & 0xFF;
                                    int b_old = pk & 0xFF;

                                    float t = (delta >= seam_half_width) ? 1.0f : ((delta + seam_half_width) * inv_seam_2hw);
                                    int cdiff = Math.abs(cr - r_old) + Math.abs(cg - g_old) + Math.abs(cb - b_old);
                                    if( cdiff > 24 && t < 1.0f ) {
                                        float steep = 1.0f + (cdiff - 24) * (1.0f / 42.0f);
                                        t = Math.max(0.0f, Math.min(1.0f, 0.5f + (t - 0.5f) * steep));
                                    }
                                    float alpha = t * t * (3.0f - 2.0f * t) * edge_guard;
                                    int ia = Math.round(alpha * 256.0f);
                                    if( ia <= 0 ) continue;

                                    int out_r = r_old + (((cr - r_old) * ia) >> 8);
                                    int out_g = g_old + (((cg - g_old) * ia) >> 8);
                                    int out_b = b_old + (((cb - b_old) * ia) >> 8);
                                    int q_new = encodeVoronoiDistQ(dist_new_f, dist_to_q, px, py);
                                    int out_q = (ia >= 128) ? Math.min(q_old, q_new) : q_old;

                                    canvas_row[rx_idx] = (out_q << 24) | (out_r << 16) | (out_g << 8) | out_b;
                                    row_dirty = true;
                                }
                            }
                        }

                        if( row_dirty ) {
                            worker_slab.position(row_start);
                            worker_slab.put(canvas_row, 0, row_w);
                        }
                    }
                };

                if( t_id < n_threads - 1 ) {
                    workers[t_id] = new Thread(slice_task, "SuperPanoWorker-" + t_id);
                    workers[t_id].start();
                }
                else {
                    slice_task.run();
                }
            }

            if( workers != null ) {
                for(Thread w : workers) {
                    if( w != null ) {
                        try {
                            w.join();
                        }
                        catch(InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                }
            }
        }

        // Synchronously unmap & close single-tile off-heap SharedMemory & release trig tables BEFORE allocating final Bitmap!
        //noinspection UnusedAssignment
        tile_pixels = null;
        if( tile_mem != null ) {
            tile_mem.close();
            tile_mem = null;
        }
        //noinspection UnusedAssignment
        tile_row_buf = null;
        //noinspection UnusedAssignment
        sin_yaw_tab = null;
        //noinspection UnusedAssignment
        cos_yaw_tab = null;
        //noinspection UnusedAssignment
        sin_pitch_tab = null;
        //noinspection UnusedAssignment
        cos_pitch_tab = null;

        // Determine output crop rectangle (row-buffered bulk IntBuffer reads for 10x speed on 200-400MP canvases)
        int crop_x0 = 0, crop_y0 = 0, crop_x1 = panorama_width - 1, crop_y1 = panorama_height - 1;
        int [] scan_row = new int[panorama_width];
        if( crop ) {
            // Exact O(W*H) Largest Inscribed Valid Rectangle via monotonic histogram stack
            int [] heights = new int[panorama_width];
            int [] stack = new int[panorama_width + 1];
            long best_area = 0L;

            int cur_scan_slab = -1;
            IntBuffer scan_buf = null;
            for(int y = 0; y < panorama_height; y++) {
                int s_idx = y / rows_per_slab;
                if( s_idx != cur_scan_slab ) {
                    scan_buf = accum_slabs[s_idx].duplicate();
                    cur_scan_slab = s_idx;
                }
                scan_buf.position((y % rows_per_slab) * panorama_width);
                scan_buf.get(scan_row, 0, panorama_width);
                for(int x = 0; x < panorama_width; x++) {
                    heights[x] = ((scan_row[x] & 0xFF000000) != 0) ? (heights[x] + 1) : 0;
                }
                int top = -1;
                for(int x = 0; x <= panorama_width; x++) {
                    int cur_h = (x == panorama_width) ? 0 : heights[x];
                    while( top >= 0 && cur_h < heights[stack[top]] ) {
                        int h = heights[stack[top--]];
                        int left = (top < 0) ? 0 : (stack[top] + 1);
                        int right = x - 1;
                        long area = (long) (right - left + 1) * (long) h;
                        if( area > best_area ) {
                            best_area = area;
                            crop_x0 = left;
                            crop_x1 = right;
                            crop_y1 = y;
                            crop_y0 = y - h + 1;
                        }
                    }
                    stack[++top] = x;
                }
            }

            if( best_area == 0L || crop_x1 <= crop_x0 || crop_y1 <= crop_y0 ) {
                throw new PanoramaProcessorException(PanoramaProcessorException.FAILED_TO_CROP);
            }
        }
        else {
            // Uncropped mode: still trim completely empty outer margin padding
            int min_x = panorama_width, max_x = -1, min_y = panorama_height, max_y = -1;
            int cur_scan_slab = -1;
            IntBuffer scan_buf = null;
            for(int y = 0; y < panorama_height; y++) {
                int s_idx = y / rows_per_slab;
                if( s_idx != cur_scan_slab ) {
                    scan_buf = accum_slabs[s_idx].duplicate();
                    cur_scan_slab = s_idx;
                }
                scan_buf.position((y % rows_per_slab) * panorama_width);
                scan_buf.get(scan_row, 0, panorama_width);
                for(int x = 0; x < panorama_width; x++) {
                    if( (scan_row[x] & 0xFF000000) != 0 ) {
                        if( x < min_x ) min_x = x;
                        if( x > max_x ) max_x = x;
                        if( y < min_y ) min_y = y;
                        if( y > max_y ) max_y = y;
                    }
                }
            }
            if( max_x >= min_x && max_y >= min_y ) {
                crop_x0 = min_x;
                crop_x1 = max_x;
                crop_y0 = min_y;
                crop_y1 = max_y;
            }
        }
        //noinspection UnusedAssignment
        scan_row = null;

        // Synchronously unmap & close any off-heap slabs outside [crop_y0 .. crop_y1] BEFORE allocating final_panorama!
        int first_used_slab = crop_y0 / rows_per_slab;
        int last_used_slab = crop_y1 / rows_per_slab;
        for(int s = 0; s < num_slabs; s++) {
            if( s < first_used_slab || s > last_used_slab ) {
                accum_slabs[s] = null;
                if( slab_mem[s] != null ) {
                    slab_mem[s].close();
                    slab_mem[s] = null;
                }
            }
        }

        int out_w = crop_x1 - crop_x0 + 1;
        int out_h = crop_y1 - crop_y0 + 1;
        int downsample = 1;
        Bitmap final_panorama;
        try {
            final_panorama = Bitmap.createBitmap(out_w, out_h, Bitmap.Config.ARGB_8888);
        }
        catch(OutOfMemoryError e) {
            // Graceful safety net if another OS process consumed RAM mid-stitch: stream 2x downsampled output instead of crashing
            Log.e(TAG, "OOM creating full-res " + out_w + "x" + out_h + " Bitmap, falling back to 2x downsample", e);
            System.gc();
            downsample = 2;
            out_w = Math.max(1, out_w / 2);
            out_h = Math.max(1, out_h / 2);
            final_panorama = Bitmap.createBitmap(out_w, out_h, Bitmap.Config.ARGB_8888);
        }

        int [] row_pixels = new int[out_w];
        int [] src_row_buf = (downsample > 1) ? new int[crop_x1 - crop_x0 + 1] : row_pixels;
        int crop_w = crop_x1 - crop_x0 + 1;

        int active_slab = first_used_slab;
        IntBuffer transfer_slab = accum_slabs[active_slab].duplicate();
        for(int y = 0; y < out_h; y++) {
            int src_y = crop_y0 + y * downsample;
            int slab_idx = src_y / rows_per_slab;
            if( slab_idx > active_slab ) {
                // Synchronously unmap & free completed 32MB off-heap SharedMemory slabs as rows fault into final_panorama,
                // keeping physical RSS flat (~1.05x) instead of doubling!
                for(int s = active_slab; s < slab_idx; s++) {
                    accum_slabs[s] = null;
                    if( slab_mem[s] != null ) {
                        slab_mem[s].close();
                        slab_mem[s] = null;
                    }
                }
                active_slab = slab_idx;
                transfer_slab = accum_slabs[active_slab].duplicate();
            }
            int src_row = (src_y % rows_per_slab) * panorama_width + crop_x0;
            transfer_slab.position(src_row);
            transfer_slab.get(src_row_buf, 0, crop_w);
            if( downsample == 1 ) {
                for(int x = 0; x < out_w; x++) {
                    int pk = row_pixels[x];
                    row_pixels[x] = ((pk & 0xFF000000) != 0) ? (pk | 0xFF000000) : 0xFF000000;
                }
            }
            else {
                for(int x = 0; x < out_w; x++) {
                    int pk = src_row_buf[x * downsample];
                    row_pixels[x] = ((pk & 0xFF000000) != 0) ? (pk | 0xFF000000) : 0xFF000000;
                }
            }
            final_panorama.setPixels(row_pixels, 0, out_w, 0, y, out_w, 1);
        }

        if( MyDebug.LOG ) {
            Log.d(TAG, "Super Panorama Spherical Map Engine complete: " + out_w + "x" + out_h +
                    " (" + ((long) out_w * out_h / 1_000_000L) + "MP, downsample=" + downsample + ")");
        }
        return final_panorama;
        }
        finally {
            if( tile_mem != null ) {
                tile_mem.close();
            }
            for(int s = 0; s < num_slabs; s++) {
                accum_slabs[s] = null;
                if( slab_mem[s] != null ) {
                    slab_mem[s].close();
                    slab_mem[s] = null;
                }
            }
            if( first_bmp != null && !first_bmp.isRecycled() ) {
                first_bmp.recycle();
            }
        }
    }

    public Bitmap panorama(List<Bitmap> bitmaps, float panorama_pics_per_screen, float camera_angle_y, final boolean crop) throws PanoramaProcessorException {
        return panorama(bitmaps, panorama_pics_per_screen, camera_angle_y, crop, 0, 0);
    }

    public Bitmap panorama(final List<Bitmap> bitmaps, float panorama_pics_per_screen, float camera_angle_y, final boolean crop, int grid_cols, int grid_rows) throws PanoramaProcessorException {
        if( MyDebug.LOG ) {
            Log.d(TAG, "panorama");
            Log.d(TAG, "camera_angle_y: " + camera_angle_y);
            Log.d(TAG, "grid: " + grid_cols + "x" + grid_rows);
        }

        if( bitmaps == null || bitmaps.isEmpty() ) {
            throw new PanoramaProcessorException(PanoramaProcessorException.INVALID_N_IMAGES);
        }

        long time_s = 0;
        if( MyDebug.LOG )
            time_s = System.currentTimeMillis();

        int bitmap_width = bitmaps.get(0).getWidth();
        int bitmap_height = bitmaps.get(0).getHeight();
        if( MyDebug.LOG ) {
            Log.d(TAG, "bitmap_width: " + bitmap_width);
            Log.d(TAG, "bitmap_height: " + bitmap_height);
        }

        for(int i=1;i<bitmaps.size();i++) {
            Bitmap bitmap = bitmaps.get(i);
            if( bitmap.getWidth() != bitmap_width || bitmap.getHeight() != bitmap_height ) {
                Log.e(TAG, "bitmaps not of equal sizes");
                throw new PanoramaProcessorException(PanoramaProcessorException.UNEQUAL_SIZES);
            }
        }

        if( grid_cols > 1 && grid_rows > 1 ) {
            SuperPanoramaTileSource source = new SuperPanoramaTileSource() {
                @Override
                public int count() {
                    return bitmaps.size();
                }

                @Override
                public Bitmap loadTile(int index) {
                    Bitmap bmp = bitmaps.get(index);
                    bitmaps.set(index, null);
                    return bmp;
                }
            };
            Bitmap result = renderSuperPanorama(source, null, panorama_pics_per_screen, 0.0f, camera_angle_y, crop, grid_cols, grid_rows, 1.0f);
            for(Bitmap bmp : bitmaps) {
                if( bmp != null && bmp != result ) {
                    bmp.recycle();
                }
            }
            bitmaps.clear();
            return result;
        }

        final int slice_width = (int) (bitmap_width / panorama_pics_per_screen);
        final int offset_x = (bitmap_width - slice_width)/2;
        final double camera_angle = Math.toRadians(camera_angle_y);
        // blend_hwidth is the half-width of the region that we blend between.
        // N.B., when using blendPyramids(), the region we actually have blending over is only half
        // of the width of the images it receives to blend receive (i.e., the blend region width
        // is equal to blend_hwidth), because of the code to find a best path.
        // Reduced to bitmap_width/10.0f to improve performance.
        //final int blend_hwidth = 0;
        //final int blend_hwidth = nextPowerOf2(bitmap_width/20);
        //final int blend_hwidth = nextPowerOf2(bitmap_width/10);
        //final int blend_hwidth = nextMultiple((int)(bitmap_width/6.1f+0.5f), getBlendDimension()/2);
        final int blend_hwidth = nextMultiple((int)(bitmap_width/10.0f+0.5f), getBlendDimension()/2);
        //final int blend_hwidth = nextPowerOf2(bitmap_width/5);
        final int align_hwidth = bitmap_width/10;
        //final int align_hwidth = bitmap_width/5;
        if( MyDebug.LOG ) {
            Log.d(TAG, "    blend_hwidth: " + blend_hwidth);
            Log.d(TAG, "    align_hwidth: " + align_hwidth);
        }

        List<Matrix> cumulative_transforms = new ArrayList<>(); // i-th entry is the transform to apply to the i-th bitmap so that it's aligned to the same space as the 1st bitmap

        List<Integer> align_x_values = new ArrayList<>();
        List<Integer> dst_offset_x_values = new ArrayList<>();

        computePanoramaTransforms(cumulative_transforms, align_x_values, dst_offset_x_values, bitmaps,
                bitmap_width, bitmap_height, offset_x, slice_width, align_hwidth, time_s);

        // note that we crop the panorama_width later on, but for now we still need an estimate, before finalising
        // the transforms
        int panorama_width = (bitmaps.size()*slice_width+2*offset_x);
        if( MyDebug.LOG ) {
            Log.d(TAG, "original panorama_width: " + panorama_width);
        }

        adjustPanoramaTransforms(bitmaps, cumulative_transforms, panorama_width, slice_width, bitmap_width, bitmap_height);
        if( MyDebug.LOG )
            Log.d(TAG, "### time after adjusting transforms: " + (System.currentTimeMillis() - time_s));

        //adjustExposures(bitmaps, time_s);
        float ratio_brightnesses = adjustExposuresLocal(bitmaps, bitmap_width, bitmap_height, slice_width, time_s);

        int panorama_height = bitmap_height;
        int crop_x0 = 0;
        int crop_y0 = 0;

        if( crop ) {
            // compute crop regions
            int crop_x1 = bitmap_width-1;
            int crop_y1 = bitmap_height-1;
            for(int i=0;i<bitmaps.size();i++) {
                float [] points = new float[8];

                points[0] = 0.0f;
                points[1] = 0.0f;

                points[2] = bitmap_width-1.0f;
                points[3] = 0.0f;

                points[4] = 0.0f;
                points[5] = bitmap_height-1.0f;

                points[6] = bitmap_width-1.0f;
                points[7] = bitmap_height-1.0f;

                cumulative_transforms.get(i).mapPoints(points);

                crop_y0 = Math.max(crop_y0, (int)points[1]);
                crop_y0 = Math.max(crop_y0, (int)points[3]);

                crop_y1 = Math.min(crop_y1, (int)points[5]);
                crop_y1 = Math.min(crop_y1, (int)points[7]);

                if( MyDebug.LOG ) {
                    Log.d(TAG, "i: " + i);
                    Log.d(TAG, "    points[0]: " + points[0]);
                    Log.d(TAG, "    points[1]: " + points[1]);
                    Log.d(TAG, "    points[2]: " + points[2]);
                    Log.d(TAG, "    points[3]: " + points[3]);
                    Log.d(TAG, "    points[4]: " + points[4]);
                    Log.d(TAG, "    points[5]: " + points[5]);
                    Log.d(TAG, "    points[6]: " + points[6]);
                    Log.d(TAG, "    points[7]: " + points[7]);
                }
                if( i == 0 ) {
                    crop_x0 = Math.max(crop_x0, (int)points[0]);
                    crop_x0 = Math.max(crop_x0, (int)points[4]);
                }
                if( i == bitmaps.size()-1 ) {
                    crop_x1 = Math.min(crop_x1, (int)points[2]);
                    crop_x1 = Math.min(crop_x1, (int)points[6]);
                }
            }

            panorama_width -= (bitmap_width - 1) - crop_x1;
            panorama_width -= crop_x0;
            if( MyDebug.LOG ) {
                Log.d(TAG, "crop_x0: " + crop_x0);
                Log.d(TAG, "crop_x1: " + crop_x1);
                Log.d(TAG, "panorama_width: " + panorama_width);
            }
            /*if( crop_x0 > 0 ) {
                // need to shift transforms over
                for(int i=0;i<bitmaps.size();i++) {
                    cumulative_transforms.get(i).postTranslate(-crop_x0, 0.0f);
                }
            }*/

            panorama_height = crop_y1 - crop_y0 + 1;
            if( MyDebug.LOG ) {
                Log.d(TAG, "crop_y0: " + crop_y0);
                Log.d(TAG, "crop_y1: " + crop_y1);
                Log.d(TAG, "panorama_height: " + panorama_height);
            }

            // take cylindrical projection into account
            int bitmap_hwidth = bitmap_width/2;
            float theta = (float)(bitmap_hwidth*camera_angle)/(float)bitmap_width;
            float yscale = (float)Math.cos(theta);
            if( MyDebug.LOG ) {
                Log.d(TAG, "theta: " + theta);
                Log.d(TAG, "yscale: " + yscale);
            }
            //yscale = 1.0f;
            crop_y0 = (int)(bitmap_height/2.0f + yscale*(crop_y0 - bitmap_height/2.0f) + 0.5f);
            crop_y1 = (int)(bitmap_height/2.0f + yscale*(crop_y1 - bitmap_height/2.0f) + 0.5f);

            panorama_height = crop_y1 - crop_y0 + 1;
            if( MyDebug.LOG ) {
                Log.d(TAG, "crop_y0: " + crop_y0);
                Log.d(TAG, "crop_y1: " + crop_y1);
                Log.d(TAG, "panorama_height: " + panorama_height);
            }

            if( panorama_height <= 0 ) {
                // can happen if the transforms are such that we move off top or bottom of screen! Better to fail gracefully
                Log.e(TAG, "crop caused panorama height to become -ve: " + panorama_height);
                throw new PanoramaProcessorException(PanoramaProcessorException.FAILED_TO_CROP);
            }
        }

        Bitmap panorama = Bitmap.createBitmap(panorama_width, panorama_height, Bitmap.Config.ARGB_8888);

        if( MyDebug.LOG )
            Log.d(TAG, "### time before rendering bitmaps: " + (System.currentTimeMillis() - time_s));
        renderPanorama(bitmaps, bitmap_width, bitmap_height, cumulative_transforms, align_x_values, dst_offset_x_values,
                blend_hwidth, slice_width, offset_x, panorama, crop_x0, crop_y0, camera_angle, time_s);
        if( MyDebug.LOG )
            Log.d(TAG, "### time after rendering bitmaps: " + (System.currentTimeMillis() - time_s));

        for(Bitmap bitmap : bitmaps) {
            bitmap.recycle();
        }
        bitmaps.clear();

        if( ratio_brightnesses >= 3.0f ) {
            if( MyDebug.LOG )
                Log.d(TAG, "apply contrast enhancement, ratio_brightnesses: " + ratio_brightnesses);

            /*if( true )
                throw new RuntimeException("ratio_brightnesses: " + ratio_brightnesses);*/

            hdrProcessor.adjustHistogram(panorama, panorama, panorama.getWidth(), panorama.getHeight(), 0.25f, 1, true, time_s);
            if( MyDebug.LOG )
                Log.d(TAG, "### time after adjustHistogram: " + (System.currentTimeMillis() - time_s));
        }

        if( MyDebug.LOG )
            Log.d(TAG, "panorama complete!");

        if( MyDebug.LOG )
            Log.d(TAG, "### time taken for panorama: " + (System.currentTimeMillis() - time_s));

        return panorama;
    }

}
