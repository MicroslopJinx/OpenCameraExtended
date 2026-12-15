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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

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

    public interface SuperPanoramaProgressListener {
        void onProgress(String stage);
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
     *  Conservatively budgeted to stay within fast physical RAM without triggering zRAM swap thrashing or
     *  prolonged thermal throttling during multi-tile stitching and final Bitmap/JPEG handoff.
     */
    public static long computeSuperPanoramaMaxCanvasPixels(long total_mem_bytes, long avail_mem_bytes, boolean low_memory) {
        return computeSuperPanoramaMaxCanvasPixels(total_mem_bytes, avail_mem_bytes, low_memory, 0L);
    }

    public static long computeSuperPanoramaMaxCanvasPixels(long total_mem_bytes, long avail_mem_bytes, boolean low_memory, long tile_reserve_bytes) {
        if( low_memory ) {
            return 36_000_000L;
        }
        final long MB = 1024L * 1024L;
        long reserve_bytes = 1500L * MB; // leave >= 1.5 GB untouched OS & page-cache headroom to avoid zRAM thrashing
        long from_avail = (avail_mem_bytes > reserve_bytes) ? ((avail_mem_bytes - reserve_bytes) * 35L / 100L) : 0L;
        long from_total = (total_mem_bytes > 0L) ? (total_mem_bytes * 12L / 100L) : 0L;
        long budget_bytes;
        if( avail_mem_bytes > 0L && total_mem_bytes > 0L ) {
            budget_bytes = Math.min(from_total, from_avail);
        }
        else if( total_mem_bytes > 0L ) {
            budget_bytes = from_total / 2L;
        }
        else {
            budget_bytes = 480L * MB; // fallback 60 MP
        }
        if( tile_reserve_bytes > 0L ) {
            budget_bytes = Math.max(288L * MB, budget_bytes - tile_reserve_bytes);
        }
        // 6 bytes/pixel safely covers 4B/px ARGB_8888 off-heap slabs plus progressive slab-by-slab unmapping
        // into the final Bitmap (~4.2B/px actual peak physical RSS) with comfortable headroom against zRAM swap
        long max_pixels = budget_bytes / 6L;
        // Cap at 150 MP (~600 MB ARGB_8888 Bitmap) so large 4x4/5x5 grids preserve full native tile resolution
        return Math.max(36_000_000L, Math.min(150_000_000L, max_pixels));
    }

    /** Computes proportional spherical angular padding (in radians) around tile bounds.
     *  Tighter on telephoto (3.5 deg) and wider on 1x/0.6x wide/ultrawide (up to 7.5 deg) so center-outward
     *  drift and wide-angle corner curvature never clip outer tiles against the canvas border.
     */
    public static double computeSuperPanoramaAngularPaddingRad(double fov_x_rad, double fov_y_rad) {
        double short_fov = Math.min(fov_x_rad, fov_y_rad);
        return Math.max(Math.toRadians(3.5), Math.min(Math.toRadians(7.5), 0.16 * short_fov));
    }

    /** Computes the true angular sensor pixel density (pixels/radian) for an equirectangular canvas.
     *  Pinhole focal length f_cam only matches pixel density at the dead center pixel (theta=0),
     *  undersampling the rest of wide/ultrawide rectilinear tiles where density grows as 1/cos^2(theta).
     *  Using the denser axis's average pixels-per-radian preserves real sensor detail across the frame.
     */
    public static double computeSuperPanoramaSensorDensity(int bitmap_width, int bitmap_height,
                                                           double f_cam, double fov_x_rad, double fov_y_rad) {
        double f_x = (fov_x_rad > 1.0e-4) ? (bitmap_width / fov_x_rad) : f_cam;
        double f_y = (fov_y_rad > 1.0e-4) ? (bitmap_height / fov_y_rad) : f_cam;
        return Math.max(f_cam, Math.max(f_x, f_y));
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
        return 90_000_000L;
    }

    /** Fast packed 2x2 bilinear RGB interpolation with half-up rounding and zero 32-bit overflow.
     *  fx and fy must be in [0, 256]. Returns packed 0x00RRGGBB.
     */
    public static int bilinearSamplePackedRgb(int c00, int c10, int c01, int c11, int fx, int fy) {
        int ifx = 256 - fx;
        int ify = 256 - fy;
        int rb0 = (((c00 & 0x00FF00FF) * ifx + (c10 & 0x00FF00FF) * fx + 0x00800080) >>> 8) & 0x00FF00FF;
        int g0  = (((c00 & 0x0000FF00) * ifx + (c10 & 0x0000FF00) * fx + 0x00008000) >>> 8) & 0x0000FF00;
        int rb1 = (((c01 & 0x00FF00FF) * ifx + (c11 & 0x00FF00FF) * fx + 0x00800080) >>> 8) & 0x00FF00FF;
        int g1  = (((c01 & 0x0000FF00) * ifx + (c11 & 0x0000FF00) * fx + 0x00008000) >>> 8) & 0x0000FF00;
        int rb  = ((rb0 * ify + rb1 * fy + 0x00800080) >>> 8) & 0x00FF00FF;
        int g   = ((g0  * ify + g1  * fy + 0x00008000) >>> 8) & 0x0000FF00;
        return rb | g;
    }

    /** Runs {@code worker_body} across up to {@code n_workers} threads (n_workers-1 pool threads + caller thread)
     *  and waits for completion, rethrowing any worker failure.
     */
    private static void runParallel(ExecutorService pool, int n_workers, Runnable worker_body) {
        if( n_workers <= 1 || pool == null ) {
            worker_body.run();
            return;
        }
        final int bg_tasks = n_workers - 1;
        final CountDownLatch latch = new CountDownLatch(bg_tasks);
        final AtomicReference<Throwable> worker_err = new AtomicReference<>();
        Runnable wrapped = () -> {
            try {
                worker_body.run();
            }
            catch(Throwable t) {
                worker_err.compareAndSet(null, t);
            }
            finally {
                latch.countDown();
            }
        };
        for(int k = 0; k < bg_tasks; k++) {
            pool.execute(wrapped);
        }
        try {
            worker_body.run();
        }
        catch(Throwable t) {
            worker_err.compareAndSet(null, t);
        }
        try {
            latch.await();
        }
        catch(InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        Throwable err = worker_err.get();
        if( err != null ) {
            if( err instanceof Error ) throw (Error) err;
            if( err instanceof RuntimeException ) throw (RuntimeException) err;
            throw new RuntimeException(err);
        }
    }

    // Precomputed IEC 61966-2-1 sRGB -> linear-light EOTF table for physically accurate exposure equalization
    private static final float [] SRGB_TO_LIN = new float[256];
    static {
        for(int i = 0; i < 256; i++) {
            float u = i / 255.0f;
            SRGB_TO_LIN[i] = (u <= 0.04045f) ? (u / 12.92f) : (float) Math.pow((u + 0.055) / 1.055, 2.4);
        }
    }

    private static int linearToSrgbByte(float lin) {
        if( lin <= 0.0f ) return 0;
        if( lin >= 1.0f ) return 255;
        float srgb = (lin <= 0.0031308f) ? (12.92f * lin) : (1.055f * (float) Math.pow(lin, 1.0 / 2.4) - 0.055f);
        int v = Math.round(srgb * 255.0f);
        return Math.max(0, Math.min(255, v));
    }

    /** Builds a 256-entry sRGB LUT applying linear-light exposure gain {@code lin_gain} and gentle tone-curve
     *  gamma adjustment {@code gamma_adj}, with a C1-smooth highlight shoulder above K=0.78 when brightening
     *  so bright skies/clouds never hard-clip or shift hue while preserving exact 0->0 and 255->255 endpoints.
     */
    public static void buildPhotometricChannelLut(int [] out_lut, float lin_gain, float gamma_adj) {
        if( Math.abs(lin_gain - 1.0f) <= 1.0e-3f && Math.abs(gamma_adj - 1.0f) <= 1.0e-3f ) {
            for(int v = 0; v < 256; v++) {
                out_lut[v] = v;
            }
            return;
        }
        // Adaptive highlight shoulder knee gives extra HDR highlight headroom when lifting dark-metered sky tiles
        final float K = (lin_gain > 1.5f) ? Math.max(0.60f, 0.78f - 0.08f * (lin_gain - 1.5f)) : 0.78f;
        final float H = 1.0f - K;
        final boolean use_shoulder = (lin_gain > 1.0f);
        final float M = lin_gain - K;
        final float a = use_shoulder ? (M / H) : 1.0f;
        final boolean use_gamma = (Math.abs(gamma_adj - 1.0f) > 1.0e-3f);

        for(int v = 0; v < 256; v++) {
            float x = SRGB_TO_LIN[v];
            if( use_gamma && x > 0.0f ) {
                x = (float) Math.pow(x, gamma_adj);
            }
            float y = x * lin_gain;
            if( use_shoulder && y > K ) {
                // Rational C1 shoulder mapping [K, lin_gain] -> [K, 1.0] with dy_out/dy = 1 at K and exact 1.0 at x=1.0
                float t = (y - K) / M;
                y = K + H * ((a * t) / (1.0f + (a - 1.0f) * t));
            }
            out_lut[v] = linearToSrgbByte(y);
        }
    }

    /** Builds a center-outward, connectivity-maximizing tile stitching order for a serpentine 2D grid.
     *  Starting at the center tile halves the maximum drift lever-arm on large grids (e.g. 5x5: 4 hops
     *  instead of 8) and ensures every non-axis tile overlaps two already-placed orthogonal neighbors.
     */
    public static int [] buildCenterOutwardTileOrder(int grid_cols, int grid_rows, int n_tiles) {
        int [][] grid_to_cap = new int[grid_rows][grid_cols];
        for(int r = 0; r < grid_rows; r++) {
            Arrays.fill(grid_to_cap[r], -1);
        }
        int total = 0;
        for(int i = 0; i < n_tiles; i++) {
            int r = i / grid_cols;
            int c = (r % 2 == 0) ? (i % grid_cols) : ((grid_cols - 1) - (i % grid_cols));
            if( r >= 0 && r < grid_rows && c >= 0 && c < grid_cols ) {
                grid_to_cap[r][c] = i;
                total++;
            }
        }
        int [] order = new int[total];
        if( total == 0 ) {
            return order;
        }

        double r_mid = (grid_rows - 1) / 2.0;
        double c_mid = (grid_cols - 1) / 2.0;
        int start_r = -1, start_c = -1;
        double best_start_d2 = Double.POSITIVE_INFINITY;
        for(int r = 0; r < grid_rows; r++) {
            for(int c = 0; c < grid_cols; c++) {
                if( grid_to_cap[r][c] < 0 ) continue;
                double d2 = (r - r_mid) * (r - r_mid) + (c - c_mid) * (c - c_mid);
                if( d2 < best_start_d2 - 1.0e-9 ) {
                    best_start_d2 = d2;
                    start_r = r;
                    start_c = c;
                }
            }
        }

        boolean [][] placed = new boolean[grid_rows][grid_cols];
        placed[start_r][start_c] = true;
        order[0] = grid_to_cap[start_r][start_c];

        for(int step = 1; step < total; step++) {
            int best_r = -1, best_c = -1;
            boolean best_conn = false;
            int best_cheb = Integer.MAX_VALUE;
            int best_adj = -1;
            double best_d2 = Double.POSITIVE_INFINITY;

            for(int r = 0; r < grid_rows; r++) {
                for(int c = 0; c < grid_cols; c++) {
                    if( grid_to_cap[r][c] < 0 || placed[r][c] ) continue;
                    int adj = 0;
                    if( r > 0 && placed[r - 1][c] ) adj++;
                    if( r + 1 < grid_rows && placed[r + 1][c] ) adj++;
                    if( c > 0 && placed[r][c - 1] ) adj++;
                    if( c + 1 < grid_cols && placed[r][c + 1] ) adj++;
                    boolean conn = (adj > 0);
                    int cheb = Math.max(Math.abs(r - start_r), Math.abs(c - start_c));
                    double d2 = (r - r_mid) * (r - r_mid) + (c - c_mid) * (c - c_mid);

                    boolean better = false;
                    if( best_r < 0 ) {
                        better = true;
                    }
                    else if( conn != best_conn ) {
                        better = conn;
                    }
                    else if( cheb != best_cheb ) {
                        better = (cheb < best_cheb);
                    }
                    else if( adj != best_adj ) {
                        better = (adj > best_adj);
                    }
                    else if( d2 < best_d2 - 1.0e-9 ) {
                        better = true;
                    }
                    if( better ) {
                        best_r = r;
                        best_c = c;
                        best_conn = conn;
                        best_cheb = cheb;
                        best_adj = adj;
                        best_d2 = d2;
                    }
                }
            }
            placed[best_r][best_c] = true;
            order[step] = grid_to_cap[best_r][best_c];
        }
        return order;
    }

    /** Computes overlap-gated Signed-Gradient + Luminance ZNCC similarity in [-1, 1] (higher is better).
     *  Returns {@link Float#NEGATIVE_INFINITY} if overlapping valid samples are below {@code min_overlap_cnt}.
     *  Unlike raw SAD/unsigned-gradient error, ZNCC is invariant to brightness/exposure differences,
     *  penalizes opposite-polarity edges, and never rewards sliding into flat/featureless sky regions.
     */
    private static float evaluateSignedGradLumZncc(
            short [] t_lum, short [] t_gx, short [] t_gy, byte [] t_imask, int tw, int th,
            short [] c_lum, short [] c_gx, short [] c_gy, byte [] c_imask, int cw, int ch,
            int ox, int oy, int sample_stride, int min_overlap_cnt,
            int prior_ox, int prior_oy, int search_rad, float reg_weight) {
        int y_start = Math.max(1, -oy + 1);
        int y_end = Math.min(th - 1, ch - 1 - oy);
        int x_start = Math.max(1, -ox + 1);
        int x_end = Math.min(tw - 1, cw - 1 - ox);
        if( y_end - y_start < 4 || x_end - x_start < 4 ) {
            return Float.NEGATIVE_INFINITY;
        }

        long sum_tl = 0, sum_cl = 0;
        long sum_t2 = 0, sum_c2 = 0, sum_tc = 0;
        long sum_tg2 = 0, sum_cg2 = 0, sum_gdot = 0;
        int cnt = 0;

        for(int ty_i = y_start; ty_i < y_end; ty_i += sample_stride) {
            int tro = ty_i * tw;
            int cro = (ty_i + oy) * cw + ox;
            for(int tx_i = x_start; tx_i < x_end; tx_i += sample_stride) {
                int ti = tro + tx_i;
                int ci = cro + tx_i;
                if( t_imask[ti] != 0 && c_imask[ci] != 0 ) {
                    int tl = t_lum[ti];
                    int cl = c_lum[ci];
                    sum_tl += tl;
                    sum_cl += cl;
                    sum_t2 += tl * tl;
                    sum_c2 += cl * cl;
                    sum_tc += tl * cl;

                    int tgx = t_gx[ti], tgy = t_gy[ti];
                    int cgx = c_gx[ci], cgy = c_gy[ci];
                    sum_tg2 += tgx * tgx + tgy * tgy;
                    sum_cg2 += cgx * cgx + cgy * cgy;
                    sum_gdot += tgx * cgx + tgy * cgy;
                    cnt++;
                }
            }
        }
        if( cnt < min_overlap_cnt ) {
            return Float.NEGATIVE_INFINITY;
        }

        double inv_cnt = 1.0 / cnt;
        double var_t = sum_t2 - (double) sum_tl * sum_tl * inv_cnt;
        double var_c = sum_c2 - (double) sum_cl * sum_cl * inv_cnt;
        boolean has_lum_var = (var_t > 25.0 * cnt && var_c > 25.0 * cnt);
        double lncc = 0.0;
        if( has_lum_var ) {
            double cov = sum_tc - (double) sum_tl * sum_cl * inv_cnt;
            lncc = cov / Math.sqrt(var_t * var_c);
        }

        boolean has_grad_var = (sum_tg2 > 64.0 * cnt && sum_cg2 > 64.0 * cnt);
        double gncc = 0.0;
        if( has_grad_var ) {
            gncc = sum_gdot / Math.sqrt((double) sum_tg2 * (double) sum_cg2);
        }

        double sim;
        if( has_grad_var && has_lum_var ) {
            sim = 0.65 * gncc + 0.35 * lncc;
        }
        else if( has_grad_var ) {
            sim = 0.65 * gncc;
        }
        else if( has_lum_var ) {
            sim = 0.45 * lncc;
        }
        else {
            sim = 0.0;
        }

        float dist_norm = (Math.abs(ox - prior_ox) + Math.abs(oy - prior_oy)) / (float) Math.max(1, search_rad);
        return (float) sim - reg_weight * dist_norm;
    }

    /** Evaluates Signed-Gradient + Luminance ZNCC for a single local patch centered at (kx, ky) vs (cx, cy). */
    private static float evaluatePatchZncc(
            short [] t_lum, short [] t_gx, short [] t_gy, int tw, int kx, int ky,
            short [] c_lum, short [] c_gx, short [] c_gy, int cw, int cx, int cy,
            int patch_r, int patch_step) {
        long sum_tl = 0, sum_cl = 0;
        long sum_t2 = 0, sum_c2 = 0, sum_tc = 0;
        long sum_tg2 = 0, sum_cg2 = 0, sum_gdot = 0;
        int cnt = 0;

        for(int py_p = -patch_r; py_p <= patch_r; py_p += patch_step) {
            int tro = (ky + py_p) * tw + kx;
            int cro = (cy + py_p) * cw + cx;
            for(int px_p = -patch_r; px_p <= patch_r; px_p += patch_step) {
                int ti = tro + px_p;
                int ci = cro + px_p;
                int tl = t_lum[ti];
                int cl = c_lum[ci];
                sum_tl += tl;
                sum_cl += cl;
                sum_t2 += tl * tl;
                sum_c2 += cl * cl;
                sum_tc += tl * cl;

                int tgx = t_gx[ti], tgy = t_gy[ti];
                int cgx = c_gx[ci], cgy = c_gy[ci];
                sum_tg2 += tgx * tgx + tgy * tgy;
                sum_cg2 += cgx * cgx + cgy * cgy;
                sum_gdot += tgx * cgx + tgy * cgy;
                cnt++;
            }
        }
        if( cnt <= 0 ) {
            return -1.0f;
        }
        double inv_cnt = 1.0 / cnt;
        double var_t = sum_t2 - (double) sum_tl * sum_tl * inv_cnt;
        double var_c = sum_c2 - (double) sum_cl * sum_cl * inv_cnt;
        if( var_t <= 16.0 * cnt || var_c <= 16.0 * cnt || sum_tg2 <= 36.0 * cnt || sum_cg2 <= 36.0 * cnt ) {
            return -1.0f;
        }
        double lncc = (sum_tc - (double) sum_tl * sum_cl * inv_cnt) / Math.sqrt(var_t * var_c);
        double gncc = sum_gdot / Math.sqrt((double) sum_tg2 * (double) sum_cg2);
        return (float) (0.60 * gncc + 0.40 * lncc);
    }

    /** Bilinear sub-cell Signed-Gradient + Luminance ZNCC for arbitrary-angle 1D normal-flow edge matching
     *  (aligns diagonal wooden ceiling beams, painting frames, and wall moldings without staircase jitter).
     */
    private static float evaluatePatchZnccBilinear(
            short [] t_lum, short [] t_gx, short [] t_gy, int tw, int kx, int ky,
            short [] c_lum, short [] c_gx, short [] c_gy, byte [] c_imask, int cw, int ch,
            float cx_f, float cy_f, int patch_r) {
        int ix0 = (int) Math.floor(cx_f);
        int iy0 = (int) Math.floor(cy_f);
        if( ix0 - patch_r < 1 || ix0 + patch_r + 1 >= cw - 1 ||
            iy0 - patch_r < 1 || iy0 + patch_r + 1 >= ch - 1 ) {
            return -1.0f;
        }
        float fx = cx_f - ix0;
        float fy = cy_f - iy0;
        float w00 = (1.0f - fx) * (1.0f - fy);
        float w10 = fx * (1.0f - fy);
        float w01 = (1.0f - fx) * fy;
        float w11 = fx * fy;

        double sum_tl = 0.0, sum_cl = 0.0;
        double sum_t2 = 0.0, sum_c2 = 0.0, sum_tc = 0.0;
        double sum_tg2 = 0.0, sum_cg2 = 0.0, sum_gdot = 0.0;
        int cnt = 0;

        for(int py_p = -patch_r; py_p <= patch_r; py_p++) {
            int tro = (ky + py_p) * tw + kx;
            int cro0 = (iy0 + py_p) * cw + ix0;
            int cro1 = cro0 + cw;
            for(int px_p = -patch_r; px_p <= patch_r; px_p++) {
                int c00 = cro0 + px_p;
                if( c_imask[c00] == 0 || c_imask[c00 + 1] == 0 ||
                    c_imask[cro1 + px_p] == 0 || c_imask[cro1 + px_p + 1] == 0 ) {
                    return -1.0f;
                }
                int ti = tro + px_p;
                int c10 = c00 + 1;
                int c01 = cro1 + px_p;
                int c11 = c01 + 1;

                double tl = t_lum[ti];
                double cl = w00 * c_lum[c00] + w10 * c_lum[c10] + w01 * c_lum[c01] + w11 * c_lum[c11];
                sum_tl += tl;
                sum_cl += cl;
                sum_t2 += tl * tl;
                sum_c2 += cl * cl;
                sum_tc += tl * cl;

                double tgx = t_gx[ti], tgy = t_gy[ti];
                double cgx = w00 * c_gx[c00] + w10 * c_gx[c10] + w01 * c_gx[c01] + w11 * c_gx[c11];
                double cgy = w00 * c_gy[c00] + w10 * c_gy[c10] + w01 * c_gy[c01] + w11 * c_gy[c11];
                sum_tg2 += tgx * tgx + tgy * tgy;
                sum_cg2 += cgx * cgx + cgy * cgy;
                sum_gdot += tgx * cgx + tgy * cgy;
                cnt++;
            }
        }
        if( cnt <= 0 ) {
            return -1.0f;
        }
        double inv_cnt = 1.0 / cnt;
        double var_t = sum_t2 - sum_tl * sum_tl * inv_cnt;
        double var_c = sum_c2 - sum_cl * sum_cl * inv_cnt;
        if( var_t <= 16.0 * cnt || var_c <= 16.0 * cnt || sum_tg2 <= 36.0 * cnt || sum_cg2 <= 36.0 * cnt ) {
            return -1.0f;
        }
        double lncc = (sum_tc - sum_tl * sum_cl * inv_cnt) / Math.sqrt(var_t * var_c);
        double gncc = sum_gdot / Math.sqrt(sum_tg2 * sum_cg2);
        return (float) (0.60 * gncc + 0.40 * lncc);
    }

    /** Matches a pre-sampled (PW x PW) post-warp tile patch against the canvas around (gx, gy)
     *  using a 2x2 structure tensor to classify either:
     *    - 2D corner/texture (returns 2): out[0]=dx_px, out[1]=dy_px, out[2]=score
     *    - 1D straight edge / ceiling beam / painting side (returns 1): out[0]=nx_c, out[1]=ny_c, out[2]=d_px, out[3]=score
     *    - flat / ambiguous / out-of-overlap (returns 0)
     *  Uses true separated local-maxima gating (sep >= PR) so wide 30-60px wooden beams never
     *  self-reject against their own broad ZNCC main lobe.
     */
    private static int matchLocalStructurePatch(
            short [] tp_lum, short [] tp_gx, short [] tp_gy, int PR, int P_PAD, int PW,
            IntBuffer [] accum_slabs, int rows_per_slab, int panorama_width,
            int gx, int gy, int ds_local, int local_r,
            short [] cw_lum, short [] cw_gx, short [] cw_gy, byte [] cw_mask, byte [] cw_imask,
            int [] row_scratch, float [] norm_scores,
            float [] out) {
        // 1. Tile patch Sobel gradients + 2x2 structure tensor on interior [-PR..PR]
        double sxx = 0.0, syy = 0.0, sxy = 0.0;
        for(int py_p = -PR; py_p <= PR; py_p++) {
            int y = py_p + P_PAD;
            int r0 = (y - 1) * PW, r1 = y * PW, r2 = (y + 1) * PW;
            for(int px_p = -PR; px_p <= PR; px_p++) {
                int x = px_p + P_PAD;
                int gxv = (tp_lum[r0 + x + 1] + 2 * tp_lum[r1 + x + 1] + tp_lum[r2 + x + 1])
                        - (tp_lum[r0 + x - 1] + 2 * tp_lum[r1 + x - 1] + tp_lum[r2 + x - 1]);
                int gyv = (tp_lum[r2 + x - 1] + 2 * tp_lum[r2 + x] + tp_lum[r2 + x + 1])
                        - (tp_lum[r0 + x - 1] + 2 * tp_lum[r0 + x] + tp_lum[r0 + x + 1]);
                tp_gx[r1 + x] = (short) gxv;
                tp_gy[r1 + x] = (short) gyv;
                sxx += (double) gxv * gxv;
                syy += (double) gyv * gyv;
                sxy += (double) gxv * gyv;
            }
        }
        int n_cells_p = (2 * PR + 1) * (2 * PR + 1);
        double trace = sxx + syy;
        if( trace < 100.0 * n_cells_p ) {
            return 0;
        }
        double diff_s = sxx - syy;
        double disc = Math.sqrt(diff_s * diff_s + 4.0 * sxy * sxy);
        double lam1 = 0.5 * (trace + disc);
        double lam2 = 0.5 * (trace - disc);
        boolean is_2d_corner = (lam1 > 100.0 * n_cells_p && lam2 > 0.14 * lam1);
        boolean is_1d_edge = (!is_2d_corner && lam1 > 140.0 * n_cells_p);
        if( !is_2d_corner && !is_1d_edge ) {
            return 0;
        }

        // 2. Bulk-fetch (WW x WW) canvas window around (gx, gy) with stride ds_local
        int WR = local_r + P_PAD;
        int WW = 2 * WR + 1;
        int x_start = gx - WR * ds_local;
        int span_x = (WW - 1) * ds_local + 1;
        int valid_cnt = 0;
        for(int wy = 0; wy < WW; wy++) {
            int cy_c = gy + (wy - WR) * ds_local;
            IntBuffer slab = accum_slabs[cy_c / rows_per_slab].duplicate();
            slab.position((cy_c % rows_per_slab) * panorama_width + x_start);
            slab.get(row_scratch, 0, span_x);
            int ro = wy * WW;
            for(int wx = 0; wx < WW; wx++) {
                int px = row_scratch[wx * ds_local];
                if( (px >>> 24) > 0 ) {
                    int r = (px >>> 16) & 0xFF;
                    int g = (px >>> 8) & 0xFF;
                    int b = px & 0xFF;
                    cw_lum[ro + wx] = (short) ((77 * r + 150 * g + 29 * b) >> 8);
                    cw_mask[ro + wx] = 1;
                    valid_cnt++;
                }
                else {
                    cw_lum[ro + wx] = 0;
                    cw_mask[ro + wx] = 0;
                }
                cw_imask[ro + wx] = 0;
            }
        }
        if( valid_cnt < n_cells_p ) {
            return 0;
        }

        for(int wy = 1; wy < WW - 1; wy++) {
            int r0 = (wy - 1) * WW, r1 = wy * WW, r2 = (wy + 1) * WW;
            for(int wx = 1; wx < WW - 1; wx++) {
                if( cw_mask[r0 + wx - 1] != 0 && cw_mask[r0 + wx] != 0 && cw_mask[r0 + wx + 1] != 0 &&
                    cw_mask[r1 + wx - 1] != 0 && cw_mask[r1 + wx] != 0 && cw_mask[r1 + wx + 1] != 0 &&
                    cw_mask[r2 + wx - 1] != 0 && cw_mask[r2 + wx] != 0 && cw_mask[r2 + wx + 1] != 0 ) {
                    int gxv = (cw_lum[r0 + wx + 1] + 2 * cw_lum[r1 + wx + 1] + cw_lum[r2 + wx + 1])
                            - (cw_lum[r0 + wx - 1] + 2 * cw_lum[r1 + wx - 1] + cw_lum[r2 + wx - 1]);
                    int gyv = (cw_lum[r2 + wx - 1] + 2 * cw_lum[r2 + wx] + cw_lum[r2 + wx + 1])
                            - (cw_lum[r0 + wx - 1] + 2 * cw_lum[r0 + wx] + cw_lum[r0 + wx + 1]);
                    cw_gx[r1 + wx] = (short) gxv;
                    cw_gy[r1 + wx] = (short) gyv;
                    cw_imask[r1 + wx] = 1;
                }
            }
        }

        // 3A. 2D corner/texture matching (coarse step-2 -> true separated local-max peak gate -> fine step-1 + parabolic)
        if( is_2d_corner ) {
            // O(1) 2D prefix sum over cw_imask to guarantee 100% valid canvas patches before ZNCC
            int PWW = WW + 1;
            int [] imask_ps = new int[PWW * PWW];
            for(int wy = 0; wy < WW; wy++) {
                int r_src = wy * WW;
                int r_prev = wy * PWW;
                int r_cur = (wy + 1) * PWW;
                int row_acc = 0;
                for(int wx = 0; wx < WW; wx++) {
                    row_acc += cw_imask[r_src + wx];
                    imask_ps[r_cur + wx + 1] = imask_ps[r_prev + wx + 1] + row_acc;
                }
            }

            int c_min = -(local_r & ~1);
            int c_max = (local_r & ~1);
            int cw_c = ((c_max - c_min) >> 1) + 1;
            float [] c_scores = new float[cw_c * cw_c];
            float best_pen = -2.0f;
            float best_raw = -2.0f;
            int best_dx = 0, best_dy = 0;
            int best_ix = -1, best_iy = -1;

            for(int iy = 0; iy < cw_c; iy++) {
                int dy = c_min + (iy << 1);
                int cy = WR + dy;
                int y0 = cy - PR, y1 = cy + PR + 1;
                int r_y0 = y0 * PWW, r_y1 = y1 * PWW;
                int cro = iy * cw_c;
                for(int ix = 0; ix < cw_c; ix++) {
                    int dx = c_min + (ix << 1);
                    int cx = WR + dx;
                    int x0 = cx - PR, x1 = cx + PR + 1;
                    int v_cnt = imask_ps[r_y1 + x1] - imask_ps[r_y0 + x1] - imask_ps[r_y1 + x0] + imask_ps[r_y0 + x0];
                    float sc = (v_cnt == n_cells_p)
                            ? evaluatePatchZncc(
                                    tp_lum, tp_gx, tp_gy, PW, P_PAD, P_PAD,
                                    cw_lum, cw_gx, cw_gy, WW, cx, cy, PR, 2)
                            : -1.0f;
                    c_scores[cro + ix] = sc;
                    if( sc > -0.5f ) {
                        float pen = sc - 0.00006f * (dx * dx + dy * dy);
                        if( pen > best_pen ) {
                            best_pen = pen;
                            best_raw = sc;
                            best_dx = dx;
                            best_dy = dy;
                            best_ix = ix;
                            best_iy = iy;
                        }
                    }
                }
            }
            if( best_ix < 0 || best_raw < 0.48f ) {
                return 0;
            }

            // Find strongest TRUE separated 2D local maximum (at least PR cells away so wide corners don't self-reject)
            float second_sc = -2.0f;
            float min_sep2 = (float) (PR * PR);
            for(int iy = 0; iy < cw_c; iy++) {
                int dy = c_min + (iy << 1);
                int cro = iy * cw_c;
                for(int ix = 0; ix < cw_c; ix++) {
                    float sc = c_scores[cro + ix];
                    if( sc <= second_sc || sc < 0.35f ) continue;
                    int dx = c_min + (ix << 1);
                    float d2 = (dx - best_dx) * (dx - best_dx) + (dy - best_dy) * (dy - best_dy);
                    if( d2 < min_sep2 ) continue;
                    boolean is_local_max = true;
                    for(int ny = Math.max(0, iy - 1); ny <= Math.min(cw_c - 1, iy + 1) && is_local_max; ny++) {
                        int nro = ny * cw_c;
                        for(int nx = Math.max(0, ix - 1); nx <= Math.min(cw_c - 1, ix + 1); nx++) {
                            if( nx == ix && ny == iy ) continue;
                            if( c_scores[nro + nx] > sc ) {
                                is_local_max = false;
                                break;
                            }
                        }
                    }
                    if( is_local_max ) {
                        second_sc = sc;
                    }
                }
            }

            // Fine step-1 refinement in [-2..+2] around best coarse peak
            float ref_sc = -2.0f;
            float ref_pen = -2.0f;
            int ref_dx = best_dx, ref_dy = best_dy;
            int dx0 = Math.max(-local_r, best_dx - 2), dx1 = Math.min(local_r, best_dx + 2);
            int dy0 = Math.max(-local_r, best_dy - 2), dy1 = Math.min(local_r, best_dy + 2);
            for(int dy = dy0; dy <= dy1; dy++) {
                int cy = WR + dy;
                int r_y0 = (cy - PR) * PWW, r_y1 = (cy + PR + 1) * PWW;
                for(int dx = dx0; dx <= dx1; dx++) {
                    int cx = WR + dx;
                    int x0 = cx - PR, x1 = cx + PR + 1;
                    int v_cnt = imask_ps[r_y1 + x1] - imask_ps[r_y0 + x1] - imask_ps[r_y1 + x0] + imask_ps[r_y0 + x0];
                    if( v_cnt != n_cells_p ) continue;
                    float sc = evaluatePatchZncc(
                            tp_lum, tp_gx, tp_gy, PW, P_PAD, P_PAD,
                            cw_lum, cw_gx, cw_gy, WW, cx, cy, PR, 1);
                    if( sc > -0.5f ) {
                        float pen = sc - 0.00006f * (dx * dx + dy * dy);
                        if( pen > ref_pen ) {
                            ref_pen = pen;
                            ref_sc = sc;
                            ref_dx = dx;
                            ref_dy = dy;
                        }
                    }
                }
            }
            if( ref_sc < 0.54f || (second_sc > -0.5f && (ref_sc - second_sc) < 0.05f) ) {
                return 0;
            }

            float sub_x = 0.0f, sub_y = 0.0f;
            if( ref_dx > -local_r && ref_dx < local_r ) {
                int cy = WR + ref_dy;
                int r_y0 = (cy - PR) * PWW, r_y1 = (cy + PR + 1) * PWW;
                int cxl = WR + ref_dx - 1, cxr = WR + ref_dx + 1;
                int vl = imask_ps[r_y1 + cxl + PR + 1] - imask_ps[r_y0 + cxl + PR + 1] - imask_ps[r_y1 + cxl - PR] + imask_ps[r_y0 + cxl - PR];
                int vr = imask_ps[r_y1 + cxr + PR + 1] - imask_ps[r_y0 + cxr + PR + 1] - imask_ps[r_y1 + cxr - PR] + imask_ps[r_y0 + cxr - PR];
                float sl = (vl == n_cells_p) ? evaluatePatchZncc(tp_lum, tp_gx, tp_gy, PW, P_PAD, P_PAD,
                        cw_lum, cw_gx, cw_gy, WW, cxl, cy, PR, 1) : -1.0f;
                float sr = (vr == n_cells_p) ? evaluatePatchZncc(tp_lum, tp_gx, tp_gy, PW, P_PAD, P_PAD,
                        cw_lum, cw_gx, cw_gy, WW, cxr, cy, PR, 1) : -1.0f;
                if( sl > -0.5f && sr > -0.5f ) {
                    float denom = sl - 2.0f * ref_sc + sr;
                    if( denom < -1.0e-4f ) {
                        sub_x = Math.max(-0.5f, Math.min(0.5f, 0.5f * (sl - sr) / denom));
                    }
                }
            }
            if( ref_dy > -local_r && ref_dy < local_r ) {
                int cx = WR + ref_dx;
                int x0 = cx - PR, x1 = cx + PR + 1;
                int cyu = WR + ref_dy - 1, cyd = WR + ref_dy + 1;
                int vu = imask_ps[(cyu + PR + 1) * PWW + x1] - imask_ps[(cyu - PR) * PWW + x1] - imask_ps[(cyu + PR + 1) * PWW + x0] + imask_ps[(cyu - PR) * PWW + x0];
                int vd = imask_ps[(cyd + PR + 1) * PWW + x1] - imask_ps[(cyd - PR) * PWW + x1] - imask_ps[(cyd + PR + 1) * PWW + x0] + imask_ps[(cyd - PR) * PWW + x0];
                float su = (vu == n_cells_p) ? evaluatePatchZncc(tp_lum, tp_gx, tp_gy, PW, P_PAD, P_PAD,
                        cw_lum, cw_gx, cw_gy, WW, cx, cyu, PR, 1) : -1.0f;
                float sd = (vd == n_cells_p) ? evaluatePatchZncc(tp_lum, tp_gx, tp_gy, PW, P_PAD, P_PAD,
                        cw_lum, cw_gx, cw_gy, WW, cx, cyd, PR, 1) : -1.0f;
                if( su > -0.5f && sd > -0.5f ) {
                    float denom = su - 2.0f * ref_sc + sd;
                    if( denom < -1.0e-4f ) {
                        sub_y = Math.max(-0.5f, Math.min(0.5f, 0.5f * (su - sd) / denom));
                    }
                }
            }
            out[0] = (ref_dx + sub_x) * ds_local;
            out[1] = (ref_dy + sub_y) * ds_local;
            out[2] = ref_sc;
            return 2;
        }

        // 3B. 1D straight edge / beam normal-flow matching strictly perpendicular to the edge
        double ang = 0.5 * Math.atan2(2.0 * sxy, sxx - syy);
        float nx_c = (float) Math.cos(ang);
        float ny_c = (float) Math.sin(ang);
        int n_len = 2 * local_r + 1;
        float p1_pen = -2.0f;
        float p1_sc = -2.0f;
        int p1_k = 0;
        boolean found_p1 = false;

        for(int k = -local_r; k <= local_r; k++) {
            float sc = evaluatePatchZnccBilinear(
                    tp_lum, tp_gx, tp_gy, PW, P_PAD, P_PAD,
                    cw_lum, cw_gx, cw_gy, cw_imask, WW, WW,
                    WR + k * nx_c, WR + k * ny_c, PR);
            norm_scores[k + local_r] = sc;
            if( sc > -0.5f ) {
                float pen = sc - 0.00006f * (k * k);
                if( pen > p1_pen ) {
                    p1_pen = pen;
                    p1_sc = sc;
                    p1_k = k;
                    found_p1 = true;
                }
            }
        }
        if( !found_p1 || p1_sc < 0.58f ) {
            return 0;
        }

        // Only reject against a TRUE separated 1D local maximum (|k - p1_k| >= PR), never the beam's own broad shoulder!
        float p2_sc = -2.0f;
        for(int i = 0; i < n_len; i++) {
            int k = i - local_r;
            if( Math.abs(k - p1_k) < PR ) continue;
            float sc = norm_scores[i];
            if( sc <= p2_sc || sc < 0.40f ) continue;
            boolean is_local_max;
            if( i == 0 ) {
                is_local_max = (n_len > 1 && norm_scores[1] > -0.5f && sc > norm_scores[1] + 0.005f);
            }
            else if( i == n_len - 1 ) {
                is_local_max = (n_len > 1 && norm_scores[i - 1] > -0.5f && sc > norm_scores[i - 1] + 0.005f);
            }
            else {
                is_local_max = (sc >= norm_scores[i - 1] && sc >= norm_scores[i + 1]);
            }
            if( is_local_max ) {
                p2_sc = sc;
            }
        }
        if( p2_sc > -0.5f && (p1_sc - p2_sc) < 0.05f ) {
            return 0;
        }

        float sub_k = 0.0f;
        int p1_i = p1_k + local_r;
        if( p1_i > 0 && p1_i < n_len - 1 ) {
            float sl = norm_scores[p1_i - 1];
            float sr = norm_scores[p1_i + 1];
            if( sl > -0.5f && sr > -0.5f ) {
                float denom = sl - 2.0f * p1_sc + sr;
                if( denom < -1.0e-4f ) {
                    sub_k = Math.max(-0.5f, Math.min(0.5f, 0.5f * (sl - sr) / denom));
                }
            }
        }
        out[0] = nx_c;
        out[1] = ny_c;
        out[2] = (p1_k + sub_k) * ds_local;
        out[3] = p1_sc;
        return 1;
    }

    /** Multi-core fast crop rectangle finder for Super Panorama off-heap slabs.
     *  When {@code crop == true}, builds a strict all-valid coarse occupancy grid in parallel across all CPU cores,
     *  runs the O(grid_w * grid_h) monotonic histogram stack (~2ms), then expands all 4 edges outward 1 pixel at
     *  a time so the resulting rectangle is guaranteed 100% valid (zero black pixels) and pixel-tight.
     *  Returns {@code int[]{ crop_x0, crop_y0, crop_x1, crop_y1 }}, or {@code null} if no valid region exists.
     */
    public static int [] computeSuperPanoramaCropRect(
            final IntBuffer [] accum_slabs,
            final int panorama_width,
            final int panorama_height,
            final int rows_per_slab,
            final boolean crop,
            final ExecutorService worker_pool,
            final int worker_pool_size) {
        if( panorama_width <= 0 || panorama_height <= 0 ) {
            return null;
        }
        if( !crop ) {
            final int [] global_bounds = new int[]{ panorama_width, -1, panorama_height, -1 };
            final Object merge_lock = new Object();
            final AtomicInteger next_y = new AtomicInteger(0);
            final int n_workers = (panorama_height >= 64 && worker_pool != null) ? worker_pool_size : 1;
            runParallel(worker_pool, n_workers, () -> {
                int [] row_buf = new int[panorama_width];
                int cur_slab = -1;
                IntBuffer slab_buf = null;
                int l_min_x = panorama_width, l_max_x = -1, l_min_y = panorama_height, l_max_y = -1;
                while( true ) {
                    int y0 = next_y.getAndAdd(32);
                    if( y0 >= panorama_height ) break;
                    int y1 = Math.min(panorama_height, y0 + 32);
                    for(int y = y0; y < y1; y++) {
                        int s_idx = y / rows_per_slab;
                        if( s_idx != cur_slab ) {
                            slab_buf = accum_slabs[s_idx].duplicate();
                            cur_slab = s_idx;
                        }
                        slab_buf.position((y % rows_per_slab) * panorama_width);
                        slab_buf.get(row_buf, 0, panorama_width);
                        // Scan inward from both edges so interior pixels are skipped completely
                        int left = 0;
                        while( left < panorama_width && (row_buf[left] & 0xFF000000) == 0 ) {
                            left++;
                        }
                        if( left < panorama_width ) {
                            int right = panorama_width - 1;
                            while( right > left && (row_buf[right] & 0xFF000000) == 0 ) {
                                right--;
                            }
                            if( left < l_min_x ) l_min_x = left;
                            if( right > l_max_x ) l_max_x = right;
                            if( y < l_min_y ) l_min_y = y;
                            if( y > l_max_y ) l_max_y = y;
                        }
                    }
                }
                if( l_max_x >= l_min_x && l_max_y >= l_min_y ) {
                    synchronized( merge_lock ) {
                        if( l_min_x < global_bounds[0] ) global_bounds[0] = l_min_x;
                        if( l_max_x > global_bounds[1] ) global_bounds[1] = l_max_x;
                        if( l_min_y < global_bounds[2] ) global_bounds[2] = l_min_y;
                        if( l_max_y > global_bounds[3] ) global_bounds[3] = l_max_y;
                    }
                }
            });
            if( global_bounds[1] >= global_bounds[0] && global_bounds[3] >= global_bounds[2] ) {
                return new int[]{ global_bounds[0], global_bounds[2], global_bounds[1], global_bounds[3] };
            }
            return new int[]{ 0, 0, panorama_width - 1, panorama_height - 1 };
        }

        int min_dim = Math.min(panorama_width, panorama_height);
        int init_s = (min_dim >= 1024) ? 8 : ((min_dim >= 512) ? 4 : 1);

        for(int attempt = 0; attempt < 2; attempt++) {
            final int S = (attempt == 0) ? init_s : 1;
            final int grid_w = panorama_width / S;
            final int grid_h = panorama_height / S;
            if( grid_w <= 0 || grid_h <= 0 ) {
                if( S == 1 ) return null;
                continue;
            }

            final byte [] cell_valid = new byte[grid_w * grid_h];
            final AtomicInteger next_gy = new AtomicInteger(0);
            final int n_workers = (grid_h >= 16 && worker_pool != null) ? worker_pool_size : 1;
            final int gy_batch = (S == 1) ? 32 : 4;

            runParallel(worker_pool, n_workers, () -> {
                int [] row_buf = new int[panorama_width];
                byte [] row_ok = new byte[grid_w];
                int cur_slab = -1;
                IntBuffer slab_buf = null;
                while( true ) {
                    int gy0 = next_gy.getAndAdd(gy_batch);
                    if( gy0 >= grid_h ) break;
                    int gy1 = Math.min(grid_h, gy0 + gy_batch);
                    for(int gy = gy0; gy < gy1; gy++) {
                        Arrays.fill(row_ok, (byte) 1);
                        int py_base = gy * S;
                        for(int dy = 0; dy < S; dy++) {
                            int y = py_base + dy;
                            int s_idx = y / rows_per_slab;
                            if( s_idx != cur_slab ) {
                                slab_buf = accum_slabs[s_idx].duplicate();
                                cur_slab = s_idx;
                            }
                            slab_buf.position((y % rows_per_slab) * panorama_width);
                            slab_buf.get(row_buf, 0, panorama_width);
                            if( S == 1 ) {
                                for(int gx = 0; gx < grid_w; gx++) {
                                    if( (row_buf[gx] & 0xFF000000) == 0 ) {
                                        row_ok[gx] = 0;
                                    }
                                }
                            }
                            else {
                                for(int gx = 0; gx < grid_w; gx++) {
                                    if( row_ok[gx] == 0 ) continue;
                                    int x0 = gx * S;
                                    for(int dx = 0; dx < S; dx++) {
                                        if( (row_buf[x0 + dx] & 0xFF000000) == 0 ) {
                                            row_ok[gx] = 0;
                                            break;
                                        }
                                    }
                                }
                            }
                        }
                        System.arraycopy(row_ok, 0, cell_valid, gy * grid_w, grid_w);
                    }
                }
            });

            // Monotonic histogram stack over the coarse grid (e.g. 1500x1000 instead of 12000x8000 -> ~64x faster)
            int [] heights = new int[grid_w];
            int [] stack = new int[grid_w + 1];
            long best_area = 0L;
            int best_gx0 = 0, best_gy0 = 0, best_gx1 = -1, best_gy1 = -1;

            for(int gy = 0; gy < grid_h; gy++) {
                int ro = gy * grid_w;
                for(int gx = 0; gx < grid_w; gx++) {
                    heights[gx] = (cell_valid[ro + gx] != 0) ? (heights[gx] + 1) : 0;
                }
                int top = -1;
                for(int gx = 0; gx <= grid_w; gx++) {
                    int cur_h = (gx == grid_w) ? 0 : heights[gx];
                    while( top >= 0 && cur_h < heights[stack[top]] ) {
                        int h = heights[stack[top--]];
                        int left = (top < 0) ? 0 : (stack[top] + 1);
                        int right = gx - 1;
                        long area = (long) (right - left + 1) * (long) h;
                        if( area > best_area ) {
                            best_area = area;
                            best_gx0 = left;
                            best_gx1 = right;
                            best_gy1 = gy;
                            best_gy0 = gy - h + 1;
                        }
                    }
                    stack[++top] = gx;
                }
            }

            if( best_area == 0L ) {
                if( S == 1 ) return null;
                continue; // retry exact S=1 if valid region was thinner than S pixels
            }

            int crop_x0 = best_gx0 * S;
            int crop_x1 = (best_gx1 + 1) * S - 1;
            int crop_y0 = best_gy0 * S;
            int crop_y1 = (best_gy1 + 1) * S - 1;

            // Exact 1-pixel outward edge refinement on all 4 sides (recovers all valid boundary pixels up to S*2)
            if( S > 1 ) {
                int max_expand = S * 2;
                int [] edge_buf = new int[panorama_width];

                for(int step = 0; step < max_expand && crop_y0 > 0; step++) {
                    int y = crop_y0 - 1;
                    int span = crop_x1 - crop_x0 + 1;
                    IntBuffer sb = accum_slabs[y / rows_per_slab].duplicate();
                    sb.position((y % rows_per_slab) * panorama_width + crop_x0);
                    sb.get(edge_buf, 0, span);
                    boolean ok = true;
                    for(int k = 0; k < span; k++) {
                        if( (edge_buf[k] & 0xFF000000) == 0 ) {
                            ok = false;
                            break;
                        }
                    }
                    if( !ok ) break;
                    crop_y0--;
                }

                for(int step = 0; step < max_expand && crop_y1 < panorama_height - 1; step++) {
                    int y = crop_y1 + 1;
                    int span = crop_x1 - crop_x0 + 1;
                    IntBuffer sb = accum_slabs[y / rows_per_slab].duplicate();
                    sb.position((y % rows_per_slab) * panorama_width + crop_x0);
                    sb.get(edge_buf, 0, span);
                    boolean ok = true;
                    for(int k = 0; k < span; k++) {
                        if( (edge_buf[k] & 0xFF000000) == 0 ) {
                            ok = false;
                            break;
                        }
                    }
                    if( !ok ) break;
                    crop_y1++;
                }

                for(int step = 0; step < max_expand && crop_x0 > 0; step++) {
                    int x = crop_x0 - 1;
                    boolean ok = true;
                    for(int y = crop_y0; y <= crop_y1; y++) {
                        int pk = accum_slabs[y / rows_per_slab].get((y % rows_per_slab) * panorama_width + x);
                        if( (pk & 0xFF000000) == 0 ) {
                            ok = false;
                            break;
                        }
                    }
                    if( !ok ) break;
                    crop_x0--;
                }

                for(int step = 0; step < max_expand && crop_x1 < panorama_width - 1; step++) {
                    int x = crop_x1 + 1;
                    boolean ok = true;
                    for(int y = crop_y0; y <= crop_y1; y++) {
                        int pk = accum_slabs[y / rows_per_slab].get((y % rows_per_slab) * panorama_width + x);
                        if( (pk & 0xFF000000) == 0 ) {
                            ok = false;
                            break;
                        }
                    }
                    if( !ok ) break;
                    crop_x1++;
                }
            }

            if( crop_x1 <= crop_x0 || crop_y1 <= crop_y0 ) {
                if( S == 1 ) return null;
                continue;
            }
            return new int[]{ crop_x0, crop_y0, crop_x1, crop_y1 };
        }
        return null;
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
                camera_angle_x, camera_angle_y, crop, grid_cols, grid_rows, resolution_scale, false, true, null);
    }

    public Bitmap superPanoramaSource(SuperPanoramaTileSource source,
                                      List<float []> gyro_rotation_matrices,
                                      float panorama_pics_per_screen,
                                      float camera_angle_x,
                                      float camera_angle_y,
                                      final boolean crop,
                                      int grid_cols,
                                      int grid_rows) throws PanoramaProcessorException {
        return superPanoramaSource(source, gyro_rotation_matrices, panorama_pics_per_screen,
                camera_angle_x, camera_angle_y, crop, grid_cols, grid_rows, 1.0f, null);
    }

    public Bitmap superPanoramaSource(SuperPanoramaTileSource source,
                                      List<float []> gyro_rotation_matrices,
                                      float panorama_pics_per_screen,
                                      float camera_angle_x,
                                      float camera_angle_y,
                                      final boolean crop,
                                      int grid_cols,
                                      int grid_rows,
                                      SuperPanoramaProgressListener progress_listener) throws PanoramaProcessorException {
        return superPanoramaSource(source, gyro_rotation_matrices, panorama_pics_per_screen,
                camera_angle_x, camera_angle_y, crop, grid_cols, grid_rows, 1.0f, progress_listener);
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
        return superPanoramaSource(source, gyro_rotation_matrices, panorama_pics_per_screen,
                camera_angle_x, camera_angle_y, crop, grid_cols, grid_rows, resolution_scale, null);
    }

    public Bitmap superPanoramaSource(SuperPanoramaTileSource source,
                                      List<float []> gyro_rotation_matrices,
                                      float panorama_pics_per_screen,
                                      float camera_angle_x,
                                      float camera_angle_y,
                                      final boolean crop,
                                      int grid_cols,
                                      int grid_rows,
                                      float resolution_scale,
                                      SuperPanoramaProgressListener progress_listener) throws PanoramaProcessorException {
        return superPanoramaSource(source, gyro_rotation_matrices, panorama_pics_per_screen,
                camera_angle_x, camera_angle_y, crop, grid_cols, grid_rows, resolution_scale, false, progress_listener);
    }

    public Bitmap superPanoramaSource(SuperPanoramaTileSource source,
                                      List<float []> gyro_rotation_matrices,
                                      float panorama_pics_per_screen,
                                      float camera_angle_x,
                                      float camera_angle_y,
                                      final boolean crop,
                                      int grid_cols,
                                      int grid_rows,
                                      float resolution_scale,
                                      boolean is_front_facing,
                                      SuperPanoramaProgressListener progress_listener) throws PanoramaProcessorException {
        return superPanoramaSource(source, gyro_rotation_matrices, panorama_pics_per_screen,
                camera_angle_x, camera_angle_y, crop, grid_cols, grid_rows, resolution_scale, is_front_facing, true, progress_listener);
    }

    public Bitmap superPanoramaSource(SuperPanoramaTileSource source,
                                      List<float []> gyro_rotation_matrices,
                                      float panorama_pics_per_screen,
                                      float camera_angle_x,
                                      float camera_angle_y,
                                      final boolean crop,
                                      int grid_cols,
                                      int grid_rows,
                                      float resolution_scale,
                                      boolean is_front_facing,
                                      boolean panorama_dir_left_to_right,
                                      SuperPanoramaProgressListener progress_listener) throws PanoramaProcessorException {
        if( source == null || source.count() <= 0 ) {
            throw new PanoramaProcessorException(PanoramaProcessorException.INVALID_N_IMAGES);
        }
        return renderSuperPanorama(source, gyro_rotation_matrices, panorama_pics_per_screen,
                camera_angle_x, camera_angle_y, crop, grid_cols, grid_rows, resolution_scale,
                is_front_facing, panorama_dir_left_to_right, progress_listener);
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

    /** Converts a device-frame gyro rotation matrix captured with a front-facing camera (+Z forward,
     *  -X image-right in un-mirrored photo, +Y up) into the equivalent back-camera world frame
     *  (-Z forward, +X image-right, +Y up) via R_eff = F * R * F where F = diag(-1, +1, -1).
     */
    public static float [] convertFrontFacingGyroMatrix(float [] m) {
        if( m == null || m.length != 9 )
            return null;
        return new float[]{
                 m[0], -m[1],  m[2],
                -m[3],  m[4], -m[5],
                 m[6], -m[7],  m[8]
        };
    }

    private static float [] selectTileRotationMatrix(List<float []> gyro_matrices, int index, double ideal_yaw, double ideal_pitch, boolean is_front_facing) {
        float [] ideal = buildIdealSuperPanoramaMatrix(ideal_yaw, ideal_pitch);
        if( gyro_matrices != null && index < gyro_matrices.size() ) {
            float [] m = gyro_matrices.get(index);
            if( m != null && m.length == 9 ) {
                if( is_front_facing ) {
                    m = convertFrontFacingGyroMatrix(m);
                }
                // Forward camera vector (-Z) transformed by m is (-m[2], -m[5], -m[8])
                float gx = -m[2], gy = -m[5], gz = -m[8];
                float ix = -ideal[2], iy = -ideal[5], iz = -ideal[8];
                double g_norm = Math.sqrt(gx * gx + gy * gy + gz * gz);
                if( g_norm > 0.9 && g_norm < 1.1 ) {
                    double dot = (gx * ix + gy * iy + gz * iz) / g_norm;
                    // Use real 3D gyro matrix (capturing exact yaw, pitch & roll at shutter instant)
                    // when within 18 degrees of grid target; otherwise fall back to ideal grid pose
                    // (e.g. for stationary emulator/unit tests using testForceTargetAchieved).
                    if( dot >= Math.cos(Math.toRadians(18.0)) ) {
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

    /** Samples anti-aliased luminance of inverse-projected tile at canvas coordinate (cpx, cpy), or -1 if outside tile. */
    private static int sampleProjectedTileLum(int [] tile_arr, IntBuffer tile_pixels, int bw, int bh, float half_bw, float half_bh,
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
        int c00, c10, c01, c11;
        if( tile_arr != null ) {
            c00 = tile_arr[row0];
            c10 = tile_arr[row0 + 1];
            c01 = tile_arr[row1];
            c11 = tile_arr[row1 + 1];
        }
        else {
            c00 = tile_pixels.get(row0);
            c10 = tile_pixels.get(row0 + 1);
            c01 = tile_pixels.get(row1);
            c11 = tile_pixels.get(row1 + 1);
        }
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
                                       float resolution_scale,
                                       boolean is_front_facing,
                                       boolean panorama_dir_left_to_right,
                                       SuperPanoramaProgressListener progress_listener) throws PanoramaProcessorException {
        final long render_start_ms = System.currentTimeMillis();
        int n_tiles = Math.min(source.count(), grid_cols * grid_rows);
        if( n_tiles <= 0 ) {
            throw new PanoramaProcessorException(PanoramaProcessorException.INVALID_N_IMAGES);
        }

        final int [] tile_order = buildCenterOutwardTileOrder(grid_cols, grid_rows, n_tiles);
        Bitmap first_bmp = source.loadTile(tile_order[0]);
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
        double [] tile_ideal_yaw = new double[n_tiles];
        double min_yaw = Double.POSITIVE_INFINITY, max_yaw = Double.NEGATIVE_INFINITY;
        double min_pitch = Double.POSITIVE_INFINITY, max_pitch = Double.NEGATIVE_INFINITY;
        final double pan_sign_1d = (panorama_dir_left_to_right ? 1.0 : -1.0) * (is_front_facing ? -1.0 : 1.0);

        for(int i = 0; i < n_tiles; i++) {
            int r = i / grid_cols;
            int c = (r % 2 == 0) ? (i % grid_cols) : ((grid_cols - 1) - (i % grid_cols));
            double ideal_yaw;
            double ideal_pitch;
            if( grid_rows == 1 ) {
                ideal_yaw = pan_sign_1d * i * step_angle_x;
                ideal_pitch = 0.0;
            }
            else if( camera_angle_x_deg > 0.0f && camera_angle_y_deg > 0.0f ) {
                float [] grid_angles = MyApplicationInterface.computeSuperPanoramaGridAnglesDeg(
                        c, r, grid_cols, grid_rows, camera_angle_x_deg, camera_angle_y_deg);
                double ax_rad = Math.toRadians(grid_angles[0]);
                double ay_rad = Math.toRadians(grid_angles[1]);
                ideal_yaw = is_front_facing ? -ax_rad : ax_rad;
                ideal_pitch = ay_rad;
            }
            else {
                ideal_yaw = is_front_facing ? -(c - c_mid) * step_angle_x : (c - c_mid) * step_angle_x;
                ideal_pitch = (r_mid - r) * step_angle_y;
            }
            tile_ideal_yaw[i] = ideal_yaw;
            float [] R = selectTileRotationMatrix(gyro_rotation_matrices, i, ideal_yaw, ideal_pitch, is_front_facing);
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

        // Proportional angular padding (3.5..5.0 deg) so alignment drift never clips outer tiles
        // without wasting a huge fraction of the canvas pixel budget on blank border
        double pad_rad = computeSuperPanoramaAngularPaddingRad(fov_x_rad, fov_y_rad);
        min_yaw -= pad_rad;
        max_yaw += pad_rad;
        min_pitch = Math.max(-0.49 * Math.PI, min_pitch - pad_rad);
        max_pitch = Math.min(0.49 * Math.PI, max_pitch + pad_rad);

        double span_yaw = Math.max(0.05, max_yaw - min_yaw);
        double span_pitch = Math.max(0.05, max_pitch - min_pitch);
        double center_yaw = 0.5 * (min_yaw + max_yaw);
        double center_pitch = 0.5 * (min_pitch + max_pitch);

        // Scale spherical equirectangular canvas using true tile angular pixel density & device RAM budget
        final long tile_reserve_bytes = (long) bitmap_width * (long) bitmap_height * 6L;
        final long max_canvas_pixels = querySystemMaxCanvasPixels(tile_reserve_bytes);
        double clamped_scale = Math.max(1.0, Math.min(3.0, resolution_scale));
        double f_sensor = computeSuperPanoramaSensorDensity(bitmap_width, bitmap_height, f_cam, fov_x_rad, fov_y_rad);
        double f_pano = f_sensor * clamped_scale;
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
        int [] tile_arr = null;
        int [] tile_row_buf = null;

        // Use all available CPU cores via a reusable thread pool (pool threads + caller thread = worker_pool_size)
        // paired with dynamic work-stealing chunks so fast big/prime cores never stall waiting on slower little cores.
        final int avail_cores = Runtime.getRuntime().availableProcessors();
        final int worker_pool_size = Math.max(1, Math.min(16, avail_cores));
        ExecutorService worker_pool = (worker_pool_size > 1) ? Executors.newFixedThreadPool(worker_pool_size - 1) : null;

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

        // Prefer a single reusable Java int[] for <= 16MP tiles (<= 64MB on largeHeap) so per-pixel resampling
        // hits L1/L2 cache with direct array loads instead of billions of off-heap DirectIntBuffer.get() calls.
        // Fall back seamlessly to off-heap SharedMemory for > 16MP tiles or tight Java heaps.
        IntBuffer tile_pixels = null;
        long tile_px_count = (long) bitmap_width * (long) bitmap_height;
        if( tile_px_count <= 25_000_000L ) {
            try {
                tile_arr = new int[(int) tile_px_count];
            }
            catch(OutOfMemoryError ignored) {
                tile_arr = null;
            }
        }
        if( tile_arr == null ) {
            tile_mem = NativeOffHeapBuffer.allocate("oc_pano_tile", bitmap_width * bitmap_height * 4, cache_dir);
            tile_pixels = tile_mem.asIntBuffer();
            tile_row_buf = new int[bitmap_width];
        }
        final float f_cam_f = (float) f_cam;

        // Smooth wide-angle factor: 0.0 on telephoto (<=45 deg), ~0.45 on 1x (~70 deg), 1.0 on 0.6x ultrawide (>=100 deg)
        final float max_fov_deg = (float) Math.toDegrees(Math.max(fov_x_rad, fov_y_rad));
        final float wide_factor = Math.max(0.0f, Math.min(1.0f, (max_fov_deg - 45.0f) / 55.0f));

        // Scale-adaptive downsample factor (~420 px/radian -> keeps coarse search fast)
        final int DS = Math.max(1, Math.min(48, (int) Math.round(f_pano / 420.0)));
        final int max_search_px = Math.max(12, (int) Math.round(Math.toRadians(7.0 + 2.0 * wide_factor) * f_pano));
        final int seam_half_width = Math.max(12, (int) Math.round((0.025 + 0.010 * wide_factor) * f_pano));
        final float edge_feather_px = Math.max(8.0f, (0.03f + 0.035f * wide_factor) * Math.min(bitmap_width, bitmap_height));
        final float max_tile_radius = Math.max(16.0f, (float) (0.58 * Math.hypot(fov_x_rad, fov_y_rad) * f_pano));
        final float dist_to_q = 254.0f / max_tile_radius;
        final float q_to_dist = max_tile_radius / 254.0f;
        // On wide/ultrawide lenses, penalize extreme outer border & corners during Voronoi seam competition
        // so overlaps prefer clean interior pixels (outermost pixels with q_old==0 still render 100%).
        final float wide_edge_margin = (0.04f + 0.10f * wide_factor) * Math.min(bitmap_width, bitmap_height);
        final float inv_wide_edge_margin = (wide_edge_margin > 1.0e-3f) ? (1.0f / wide_edge_margin) : 0.0f;
        final float wide_border_pen = 0.42f * max_tile_radius * wide_factor;

        // 2D neighbor drift & confidence grid for center-outward stitching
        float [][] placed_tx = new float[grid_rows][grid_cols];
        float [][] placed_ty = new float[grid_rows][grid_cols];
        float [][] placed_conf = new float[grid_rows][grid_cols];
        boolean [][] placed_grid = new boolean[grid_rows][grid_cols];

        for(int step = 0; step < tile_order.length; step++) {
            final int i = tile_order[step];
            final long tile_start_ms = System.currentTimeMillis();
            if( progress_listener != null ) {
                progress_listener.onProgress("Tile " + (step + 1) + "/" + tile_order.length);
            }
            int grid_r = i / grid_cols;
            int grid_c = (grid_r % 2 == 0) ? (i % grid_cols) : ((grid_cols - 1) - (i % grid_cols));

            Bitmap bmp = (step == 0) ? first_bmp : source.loadTile(i);
            if( step == 0 ) {
                first_bmp = null;
            }
            if( bmp == null )
                continue;
            if( bmp.getWidth() != bitmap_width || bmp.getHeight() != bitmap_height ) {
                bmp.recycle();
                source.releaseTile(i);
                throw new PanoramaProcessorException(PanoramaProcessorException.UNEQUAL_SIZES);
            }

            if( tile_arr != null ) {
                bmp.getPixels(tile_arr, 0, bitmap_width, 0, 0, bitmap_width, bitmap_height);
            }
            else {
                for(int ry = 0; ry < bitmap_height; ry++) {
                    bmp.getPixels(tile_row_buf, 0, bitmap_width, 0, ry, bitmap_width, 1);
                    tile_pixels.position(ry * bitmap_width);
                    tile_pixels.put(tile_row_buf, 0, bitmap_width);
                }
                tile_pixels.position(0);
            }
            bmp.recycle();
            source.releaseTile(i);
            final long tile_loaded_ms = System.currentTimeMillis();

            float [] R = tile_matrices[i];
            // Tile optical axis (-R[2], -R[5], -R[8]) projected onto spherical canvas;
            // unwrap against tile_ideal_yaw[i] so even wide 270-360 deg 1D panoramas never wrap across +-PI
            double ref_yaw = Math.atan2(-R[2], R[8]);
            while( ref_yaw - tile_ideal_yaw[i] > Math.PI ) ref_yaw -= 2.0 * Math.PI;
            while( ref_yaw - tile_ideal_yaw[i] < -Math.PI ) ref_yaw += 2.0 * Math.PI;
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

            // 6-DOF Affine parameters mapping tile canvas space -> aligned canvas space around (uc_0, vc_0):
            // aligned_x = uc_0 + aff_xx*(x - uc_0) + aff_xy*(y - vc_0) + sim_tx
            // aligned_y = vc_0 + aff_yx*(x - uc_0) + aff_yy*(y - vc_0) + sim_ty
            // (Defaults to 4-DOF similarity: aff_xx = sim_a, aff_xy = -sim_b, aff_yx = sim_b, aff_yy = sim_a)
            float sim_a = 1.0f;
            float sim_b = 0.0f;
            float aff_xx = 1.0f, aff_xy = 0.0f, aff_yx = 0.0f, aff_yy = 1.0f;
            // Confidence-weighted drift prior from already-placed 4-connected neighbors
            float prior_tx = 0.0f;
            float prior_ty = 0.0f;
            float prior_w_sum = 0.0f;
            final int [] n_dr = { -1, 1, 0, 0 };
            final int [] n_dc = { 0, 0, -1, 1 };
            for(int nk = 0; nk < 4; nk++) {
                int nr = grid_r + n_dr[nk];
                int nc = grid_c + n_dc[nk];
                if( nr >= 0 && nr < grid_rows && nc >= 0 && nc < grid_cols && placed_grid[nr][nc] ) {
                    float w = placed_conf[nr][nc];
                    prior_tx += w * placed_tx[nr][nc];
                    prior_ty += w * placed_ty[nr][nc];
                    prior_w_sum += w;
                }
            }
            if( prior_w_sum > 0.0f ) {
                prior_tx /= prior_w_sum;
                prior_ty /= prior_w_sum;
            }
            float sim_tx = prior_tx;
            float sim_ty = prior_ty;
            float tile_conf = (step == 0) ? 1.0f : 0.25f;

            // 21x21 smooth structure-aware elastic parallax mesh (in source-canvas pixels)
            final int MESH_N = 21;
            float [] mesh_dx = new float[MESH_N * MESH_N];
            float [] mesh_dy = new float[MESH_N * MESH_N];
            boolean has_mesh = false;
            // Saved Stage 4 RANSAC inliers & Stage 5 observations (reused by Stage 6C seam-crossing pinning)
            float [] saved_inl_cx = null;
            float [] saved_inl_cy = null;
            float [] saved_inl_tx = null;
            float [] saved_inl_ty = null;
            float [] saved_inl_w = null;
            int saved_inl_cnt = 0;
            final int MESH_NODES = MESH_N * MESH_N;
            final float [] mesh_obs_x = new float[MESH_NODES];
            final float [] mesh_obs_y = new float[MESH_NODES];
            final float [] mesh_obs_w2d = new float[MESH_NODES];
            final float [] mesh_obs_nx = new float[MESH_NODES];
            final float [] mesh_obs_ny = new float[MESH_NODES];
            final float [] mesh_obs_nd = new float[MESH_NODES];
            final float [] mesh_obs_w1d = new float[MESH_NODES];

            // Photometric equalization LUTs (linear-light RGB exposure + WB + tone-curve) & 5x5 local vignetting/HDR residual field
            final int [] lut_r = new int[256];
            final int [] lut_g = new int[256];
            final int [] lut_b = new int[256];
            boolean apply_lut = false;
            final int GAIN_N = 5;
            final int [] gain_grid_fp = new int[GAIN_N * GAIN_N];
            boolean has_gain_grid = false;

            // Multi-scale anti-aliased Signed-Gradient+Luminance ZNCC + Harris 2D Corners + 4-DOF/6-DOF RANSAC + Elastic Mesh
            if( step > 0 && base_px1 > base_px0 + 16 * DS && base_py1 > base_py0 + 16 * DS ) {
                // 1. Build anti-aliased 1/DS grayscale + signed Sobel gradient maps for Tile i and padded Canvas window
                int tw = (base_px1 - base_px0 + 1) / DS;
                int th = (base_py1 - base_py0 + 1) / DS;

                int c_win_x0 = Math.max(0, base_px0 + Math.round(prior_tx) - max_search_px);
                int c_win_y0 = Math.max(0, base_py0 + Math.round(prior_ty) - max_search_px);
                int c_win_x1 = Math.min(panorama_width - 1, base_px1 + Math.round(prior_tx) + max_search_px);
                int c_win_y1 = Math.min(panorama_height - 1, base_py1 + Math.round(prior_ty) + max_search_px);
                int cw = (c_win_x1 - c_win_x0 + 1) / DS;
                int ch = (c_win_y1 - c_win_y0 + 1) / DS;

                if( tw >= 16 && th >= 16 && cw >= 16 && ch >= 16 ) {
                    final short [] t_lum = new short[tw * th];
                    final byte [] t_mask = new byte[tw * th];
                    final int [] sub_offs = (DS <= 2) ? new int[]{ DS / 2 } : new int[]{ DS / 4, (3 * DS) / 4 };
                    final int n_sub = sub_offs.length;
                    final int f_tw = tw, f_th = th, f_base_px0 = base_px0, f_base_py0 = base_py0;
                    final int f_cw = cw, f_ch = ch, f_c_win_x0 = c_win_x0, f_c_win_y0 = c_win_y0;
                    final int f_c_win_w = c_win_x1 - c_win_x0 + 1;
                    final int [] f_align_tile_arr = tile_arr;
                    final IntBuffer f_align_tile_pixels = tile_pixels;
                    final float [] f_align_R = R;
                    final float [] f_align_sy = sin_yaw_tab, f_align_cy = cos_yaw_tab;
                    final float [] f_align_sp = sin_pitch_tab, f_align_cp = cos_pitch_tab;

                    final AtomicInteger next_ty = new AtomicInteger(0);
                    int p1_workers = (th >= 32 && worker_pool != null) ? worker_pool_size : 1;
                    runParallel(worker_pool, p1_workers, () -> {
                        while( true ) {
                            int ty_start = next_ty.getAndAdd(8);
                            if( ty_start >= f_th ) break;
                            int ty_end = Math.min(f_th, ty_start + 8);
                            for(int ty_i = ty_start; ty_i < ty_end; ty_i++) {
                                int py_base = f_base_py0 + ty_i * DS;
                                int row_off = ty_i * f_tw;
                                for(int tx_i = 0; tx_i < f_tw; tx_i++) {
                                    int px_base = f_base_px0 + tx_i * DS;
                                    int sum = 0, cnt = 0;
                                    for(int py_off : sub_offs) {
                                        int py_s = py_base + py_off;
                                        for(int px_off : sub_offs) {
                                            int l = sampleProjectedTileLum(f_align_tile_arr, f_align_tile_pixels, bitmap_width, bitmap_height, half_bw, half_bh,
                                                    f_cam_f, f_align_R, f_align_sy, f_align_cy, f_align_sp, f_align_cp,
                                                    panorama_width, panorama_height, px_base + px_off, py_s, 6);
                                            if( l >= 0 ) {
                                                sum += l;
                                                cnt++;
                                            }
                                        }
                                    }
                                    if( cnt >= 2 || (n_sub == 1 && cnt == 1) ) {
                                        t_lum[row_off + tx_i] = (short) (sum / cnt);
                                        t_mask[row_off + tx_i] = 1;
                                    }
                                }
                            }
                        }
                    });

                    final short [] c_lum = new short[cw * ch];
                    final byte [] c_mask = new byte[cw * ch];
                    final AtomicInteger next_cy = new AtomicInteger(0);
                    int c1_workers = (ch >= 32 && worker_pool != null) ? worker_pool_size : 1;
                    runParallel(worker_pool, c1_workers, () -> {
                        int [] c_row_buf = new int[f_c_win_w];
                        int [] c_cell_sum = new int[f_cw];
                        int [] c_cell_cnt = new int[f_cw];
                        int [] c_cell_need = new int[f_cw];
                        int cur_slab = -1;
                        IntBuffer c_slab = null;
                        while( true ) {
                            int cy_start = next_cy.getAndAdd(8);
                            if( cy_start >= f_ch ) break;
                            int cy_end = Math.min(f_ch, cy_start + 8);
                            for(int cy_i = cy_start; cy_i < cy_end; cy_i++) {
                                Arrays.fill(c_cell_sum, 0);
                                Arrays.fill(c_cell_cnt, 0);
                                Arrays.fill(c_cell_need, 0);
                                int py_base = f_c_win_y0 + cy_i * DS;
                                for(int py_off : sub_offs) {
                                    int py = py_base + py_off;
                                    if( py >= panorama_height ) continue;
                                    int s_idx = py / rows_per_slab;
                                    if( s_idx != cur_slab ) {
                                        c_slab = accum_slabs[s_idx].duplicate();
                                        cur_slab = s_idx;
                                    }
                                    c_slab.position((py % rows_per_slab) * panorama_width + f_c_win_x0);
                                    c_slab.get(c_row_buf, 0, f_c_win_w);
                                    for(int cx_i = 0; cx_i < f_cw; cx_i++) {
                                        int x_off = cx_i * DS;
                                        for(int px_off : sub_offs) {
                                            int rx = x_off + px_off;
                                            if( rx >= f_c_win_w ) continue;
                                            c_cell_need[cx_i]++;
                                            int pk = c_row_buf[rx];
                                            if( (pk & 0xFF000000) != 0 ) {
                                                int r = (pk >>> 16) & 0xFF;
                                                int g = (pk >>> 8) & 0xFF;
                                                int b = pk & 0xFF;
                                                c_cell_sum[cx_i] += (r * 77 + g * 150 + b * 29) >> 8;
                                                c_cell_cnt[cx_i]++;
                                            }
                                        }
                                    }
                                }
                                int row_off = cy_i * f_cw;
                                for(int cx_i = 0; cx_i < f_cw; cx_i++) {
                                    if( c_cell_need[cx_i] > 0 && c_cell_cnt[cx_i] == c_cell_need[cx_i] ) {
                                        c_lum[row_off + cx_i] = (short) (c_cell_sum[cx_i] / c_cell_cnt[cx_i]);
                                        c_mask[row_off + cx_i] = 1;
                                    }
                                }
                            }
                        }
                    });

                    // Compute signed Sobel gradients (gx, gy) on interior valid cells so frame borders never create false edges
                    final short [] t_gx = new short[tw * th];
                    final short [] t_gy = new short[tw * th];
                    final byte [] t_imask = new byte[tw * th];
                    for(int y = 1; y < th - 1; y++) {
                        int ro = y * tw;
                        for(int x = 1; x < tw - 1; x++) {
                            int idx = ro + x;
                            if( t_mask[idx] != 0 && t_mask[idx - 1] != 0 && t_mask[idx + 1] != 0 &&
                                t_mask[idx - tw] != 0 && t_mask[idx + tw] != 0 ) {
                                t_gx[idx] = (short) (t_lum[idx + 1] - t_lum[idx - 1]);
                                t_gy[idx] = (short) (t_lum[idx + tw] - t_lum[idx - tw]);
                                t_imask[idx] = 1;
                            }
                        }
                    }

                    final short [] c_gx = new short[cw * ch];
                    final short [] c_gy = new short[cw * ch];
                    final byte [] c_imask = new byte[cw * ch];
                    for(int y = 1; y < ch - 1; y++) {
                        int ro = y * cw;
                        for(int x = 1; x < cw - 1; x++) {
                            int idx = ro + x;
                            if( c_mask[idx] != 0 && c_mask[idx - 1] != 0 && c_mask[idx + 1] != 0 &&
                                c_mask[idx - cw] != 0 && c_mask[idx + cw] != 0 ) {
                                c_gx[idx] = (short) (c_lum[idx + 1] - c_lum[idx - 1]);
                                c_gy[idx] = (short) (c_lum[idx + cw] - c_lum[idx - cw]);
                                c_imask[idx] = 1;
                            }
                        }
                    }

                    // 2. Multi-Core 2-Level Anti-Aliased Pyramid Coarse Translation Search (Signed-Gradient + Luminance ZNCC)
                    final int prior_off_x = Math.round((base_px0 + prior_tx - c_win_x0) / (float) DS);
                    final int prior_off_y = Math.round((base_py0 + prior_ty - c_win_y0) / (float) DS);
                    final int search_rad_ds = Math.max(4, max_search_px / DS);

                    // Measure expected overlap at prior offset so the search never flees into tiny/empty edge corners
                    int prior_overlap_1x = 0;
                    {
                        int ys = Math.max(1, -prior_off_y + 1);
                        int ye = Math.min(th - 1, ch - 1 - prior_off_y);
                        int xs = Math.max(1, -prior_off_x + 1);
                        int xe = Math.min(tw - 1, cw - 1 - prior_off_x);
                        for(int ty_i = ys; ty_i < ye; ty_i += 2) {
                            int tro = ty_i * tw;
                            int cro = (ty_i + prior_off_y) * cw + prior_off_x;
                            for(int tx_i = xs; tx_i < xe; tx_i += 2) {
                                if( t_imask[tro + tx_i] != 0 && c_imask[cro + tx_i] != 0 ) {
                                    prior_overlap_1x++;
                                }
                            }
                        }
                    }
                    final int min_overlap_1x = Math.max(30, (int) (0.35f * prior_overlap_1x));

                    // Build 2x box-filtered coarse pyramid level so step=1 never skips sharp edges in complex scenes
                    final int MAX_PEAKS = 3;
                    final int [] peak_ox = new int[MAX_PEAKS];
                    final int [] peak_oy = new int[MAX_PEAKS];
                    final float [] peak_sc = new float[MAX_PEAKS];
                    Arrays.fill(peak_sc, Float.NEGATIVE_INFINITY);
                    int n_peaks = 0;

                    if( tw >= 32 && th >= 32 && cw >= 32 && ch >= 32 ) {
                        final int tw2 = tw / 2, th2 = th / 2;
                        final int cw2 = cw / 2, ch2 = ch / 2;
                        final short [] t_lum2 = new short[tw2 * th2];
                        final byte [] t_mask2 = new byte[tw2 * th2];
                        for(int y2 = 0; y2 < th2; y2++) {
                            int r0_src = (y2 * 2) * tw;
                            int r1_src = r0_src + tw;
                            int r_dst = y2 * tw2;
                            for(int x2 = 0; x2 < tw2; x2++) {
                                int x_src = x2 * 2;
                                if( t_mask[r0_src + x_src] != 0 && t_mask[r0_src + x_src + 1] != 0 &&
                                    t_mask[r1_src + x_src] != 0 && t_mask[r1_src + x_src + 1] != 0 ) {
                                    t_lum2[r_dst + x2] = (short) ((t_lum[r0_src + x_src] + t_lum[r0_src + x_src + 1] +
                                            t_lum[r1_src + x_src] + t_lum[r1_src + x_src + 1] + 2) >> 2);
                                    t_mask2[r_dst + x2] = 1;
                                }
                            }
                        }
                        final short [] t_gx2 = new short[tw2 * th2];
                        final short [] t_gy2 = new short[tw2 * th2];
                        final byte [] t_imask2 = new byte[tw2 * th2];
                        for(int y2 = 1; y2 < th2 - 1; y2++) {
                            int ro = y2 * tw2;
                            for(int x2 = 1; x2 < tw2 - 1; x2++) {
                                int idx = ro + x2;
                                if( t_mask2[idx] != 0 && t_mask2[idx - 1] != 0 && t_mask2[idx + 1] != 0 &&
                                    t_mask2[idx - tw2] != 0 && t_mask2[idx + tw2] != 0 ) {
                                    t_gx2[idx] = (short) (t_lum2[idx + 1] - t_lum2[idx - 1]);
                                    t_gy2[idx] = (short) (t_lum2[idx + tw2] - t_lum2[idx - tw2]);
                                    t_imask2[idx] = 1;
                                }
                            }
                        }

                        final short [] c_lum2 = new short[cw2 * ch2];
                        final byte [] c_mask2 = new byte[cw2 * ch2];
                        for(int y2 = 0; y2 < ch2; y2++) {
                            int r0_src = (y2 * 2) * cw;
                            int r1_src = r0_src + cw;
                            int r_dst = y2 * cw2;
                            for(int x2 = 0; x2 < cw2; x2++) {
                                int x_src = x2 * 2;
                                if( c_mask[r0_src + x_src] != 0 && c_mask[r0_src + x_src + 1] != 0 &&
                                    c_mask[r1_src + x_src] != 0 && c_mask[r1_src + x_src + 1] != 0 ) {
                                    c_lum2[r_dst + x2] = (short) ((c_lum[r0_src + x_src] + c_lum[r0_src + x_src + 1] +
                                            c_lum[r1_src + x_src] + c_lum[r1_src + x_src + 1] + 2) >> 2);
                                    c_mask2[r_dst + x2] = 1;
                                }
                            }
                        }
                        final short [] c_gx2 = new short[cw2 * ch2];
                        final short [] c_gy2 = new short[cw2 * ch2];
                        final byte [] c_imask2 = new byte[cw2 * ch2];
                        for(int y2 = 1; y2 < ch2 - 1; y2++) {
                            int ro = y2 * cw2;
                            for(int x2 = 1; x2 < cw2 - 1; x2++) {
                                int idx = ro + x2;
                                if( c_mask2[idx] != 0 && c_mask2[idx - 1] != 0 && c_mask2[idx + 1] != 0 &&
                                    c_mask2[idx - cw2] != 0 && c_mask2[idx + cw2] != 0 ) {
                                    c_gx2[idx] = (short) (c_lum2[idx + 1] - c_lum2[idx - 1]);
                                    c_gy2[idx] = (short) (c_lum2[idx + cw2] - c_lum2[idx - cw2]);
                                    c_imask2[idx] = 1;
                                }
                            }
                        }

                        final int prior_ox2 = prior_off_x / 2;
                        final int prior_oy2 = prior_off_y / 2;
                        final int rad2 = Math.max(3, (search_rad_ds + 1) / 2);
                        final int stride2 = (tw2 * th2 > 12000) ? 2 : 1;
                        final int min_ov2 = Math.max(16, (stride2 == 2) ? (min_overlap_1x / 4) : (min_overlap_1x / 2));
                        final int grid_span = 2 * rad2 + 1;
                        final float [] score_grid = new float[grid_span * grid_span];
                        Arrays.fill(score_grid, Float.NEGATIVE_INFINITY);
                        final AtomicInteger next_gy2 = new AtomicInteger(0);
                        int p2_workers = (grid_span >= 8 && worker_pool != null) ? worker_pool_size : 1;

                        runParallel(worker_pool, p2_workers, () -> {
                            while( true ) {
                                int row_idx = next_gy2.getAndIncrement();
                                if( row_idx >= grid_span ) break;
                                int oy2 = prior_oy2 - rad2 + row_idx;
                                int row_off = row_idx * grid_span;
                                for(int col_idx = 0; col_idx < grid_span; col_idx++) {
                                    int ox2 = prior_ox2 - rad2 + col_idx;
                                    score_grid[row_off + col_idx] = evaluateSignedGradLumZncc(
                                            t_lum2, t_gx2, t_gy2, t_imask2, tw2, th2,
                                            c_lum2, c_gx2, c_gy2, c_imask2, cw2, ch2,
                                            ox2, oy2, stride2, min_ov2,
                                            prior_ox2, prior_oy2, rad2, 0.04f);
                                }
                            }
                        });

                        // Select up to MAX_PEAKS well-separated coarse peaks so repetitive complex scenes don't trap Pass 1
                        for(int pk_i = 0; pk_i < MAX_PEAKS; pk_i++) {
                            float best_s = Float.NEGATIVE_INFINITY;
                            int best_r_idx = -1, best_c_idx = -1;
                            for(int r_idx = 0; r_idx < grid_span; r_idx++) {
                                int row_off = r_idx * grid_span;
                                int cand_oy = (prior_oy2 - rad2 + r_idx) * 2;
                                for(int c_idx = 0; c_idx < grid_span; c_idx++) {
                                    float sc = score_grid[row_off + c_idx];
                                    if( sc <= best_s ) continue;
                                    int cand_ox = (prior_ox2 - rad2 + c_idx) * 2;
                                    boolean too_close = false;
                                    for(int prev_k = 0; prev_k < n_peaks; prev_k++) {
                                        if( Math.abs(cand_ox - peak_ox[prev_k]) <= 6 && Math.abs(cand_oy - peak_oy[prev_k]) <= 6 ) {
                                            too_close = true;
                                            break;
                                        }
                                    }
                                    if( !too_close ) {
                                        best_s = sc;
                                        best_r_idx = r_idx;
                                        best_c_idx = c_idx;
                                    }
                                }
                            }
                            if( best_r_idx < 0 || best_s <= 0.05f ) break;
                            peak_ox[n_peaks] = (prior_ox2 - rad2 + best_c_idx) * 2;
                            peak_oy[n_peaks] = (prior_oy2 - rad2 + best_r_idx) * 2;
                            peak_sc[n_peaks] = best_s;
                            n_peaks++;
                        }
                    }

                    if( n_peaks == 0 ) {
                        peak_ox[0] = prior_off_x;
                        peak_oy[0] = prior_off_y;
                        n_peaks = 1;
                    }

                    // Pass 1: Refine top coarse peak candidates at full 1x DS resolution (step = 1)
                    int best_off_x = prior_off_x;
                    int best_off_y = prior_off_y;
                    float best_coarse_score = evaluateSignedGradLumZncc(
                            t_lum, t_gx, t_gy, t_imask, tw, th,
                            c_lum, c_gx, c_gy, c_imask, cw, ch,
                            prior_off_x, prior_off_y, 2, min_overlap_1x,
                            prior_off_x, prior_off_y, search_rad_ds, 0.04f);

                    int refine_rad = (tw >= 32 && th >= 32) ? 3 : search_rad_ds;
                    for(int pk_i = 0; pk_i < n_peaks; pk_i++) {
                        int cx_c = peak_ox[pk_i];
                        int cy_c = peak_oy[pk_i];
                        for(int oy = cy_c - refine_rad; oy <= cy_c + refine_rad; oy++) {
                            for(int ox = cx_c - refine_rad; ox <= cx_c + refine_rad; ox++) {
                                float sc = evaluateSignedGradLumZncc(
                                        t_lum, t_gx, t_gy, t_imask, tw, th,
                                        c_lum, c_gx, c_gy, c_imask, cw, ch,
                                        ox, oy, 2, min_overlap_1x,
                                        prior_off_x, prior_off_y, search_rad_ds, 0.04f);
                                if( sc > best_coarse_score ) {
                                    best_coarse_score = sc;
                                    best_off_x = ox;
                                    best_off_y = oy;
                                }
                            }
                        }
                    }

                    if( best_coarse_score >= 0.20f ) {
                        sim_tx = (c_win_x0 + best_off_x * DS) - base_px0;
                        sim_ty = (c_win_y0 + best_off_y * DS) - base_py0;

                        // 3. Multi-Core Harris 2D Corner Selection + ZNCC Patch Matching with Peak-Uniqueness Gating (8x8 zones)
                        final int ZONES = 8;
                        final int TOTAL_ZONES = ZONES * ZONES;
                        final int PATCH_R = 5; // 11x11 patch at 1/DS scale
                        // Wider local anchor search on 1x/0.6x so outer corner distortion/focal-length drift locks cleanly
                        final int LOCAL_RAD = Math.max(5, (int) Math.round(Math.toRadians(2.0 + 1.6 * wide_factor) * f_pano / DS));
                        final int f_best_off_x = best_off_x, f_best_off_y = best_off_y;

                        final float [] zone_tx = new float[TOTAL_ZONES];
                        final float [] zone_ty = new float[TOTAL_ZONES];
                        final float [] zone_cx = new float[TOTAL_ZONES];
                        final float [] zone_cy = new float[TOTAL_ZONES];
                        final float [] zone_score = new float[TOTAL_ZONES];
                        final boolean [] zone_valid = new boolean[TOTAL_ZONES];
                        final AtomicInteger next_zone = new AtomicInteger(0);

                        runParallel(worker_pool, worker_pool_size, () -> {
                            while( true ) {
                                int z_idx = next_zone.getAndIncrement();
                                if( z_idx >= TOTAL_ZONES ) break;
                                int zy = z_idx / ZONES;
                                int zx = z_idx % ZONES;

                                int ty0 = Math.max(PATCH_R + 1, (f_th * zy) / ZONES);
                                int ty1 = Math.min(f_th - PATCH_R - 2, (f_th * (zy + 1)) / ZONES);
                                int tx0 = Math.max(PATCH_R + 1, (f_tw * zx) / ZONES);
                                int tx1 = Math.min(f_tw - PATCH_R - 2, (f_tw * (zx + 1)) / ZONES);
                                if( tx1 <= tx0 || ty1 <= ty0 ) continue;

                                // Pick strongest true 2D Harris corner inside zone (zx, zy) — skips 1D straight edges & blank sky!
                                int best_kx = -1, best_ky = -1;
                                long best_harris = 20000L;
                                for(int ky = ty0; ky <= ty1; ky += 2) {
                                    int cy_est = ky + f_best_off_y;
                                    if( cy_est < PATCH_R + 1 || cy_est >= f_ch - PATCH_R - 1 ) continue;
                                    for(int kx = tx0; kx <= tx1; kx += 2) {
                                        int cx_est = kx + f_best_off_x;
                                        if( cx_est < PATCH_R + 1 || cx_est >= f_cw - PATCH_R - 1 ) continue;
                                        if( t_imask[ky * f_tw + kx] != 0 && c_imask[cy_est * f_cw + cx_est] != 0 ) {
                                            long sxx = 0, syy = 0, sxy = 0;
                                            for(int hy = -1; hy <= 1; hy++) {
                                                int hro = (ky + hy) * f_tw + kx;
                                                for(int hx = -1; hx <= 1; hx++) {
                                                    int gx = t_gx[hro + hx];
                                                    int gy = t_gy[hro + hx];
                                                    sxx += (long) gx * gx;
                                                    syy += (long) gy * gy;
                                                    sxy += (long) gx * gy;
                                                }
                                            }
                                            long trace = sxx + syy;
                                            long harris = (sxx * syy - sxy * sxy) - ((trace * trace) / 20L);
                                            if( harris > best_harris ) {
                                                best_harris = harris;
                                                best_kx = kx;
                                                best_ky = ky;
                                            }
                                        }
                                    }
                                }
                                if( best_kx < 0 ) continue;

                                // Verify full 11x11 template patch is valid in tile
                                boolean patch_ok = true;
                                for(int py_p = -PATCH_R; py_p <= PATCH_R && patch_ok; py_p++) {
                                    int ro = (best_ky + py_p) * f_tw + best_kx;
                                    for(int px_p = -PATCH_R; px_p <= PATCH_R; px_p++) {
                                        if( t_imask[ro + px_p] == 0 ) {
                                            patch_ok = false;
                                            break;
                                        }
                                    }
                                }
                                if( !patch_ok ) continue;

                                int pred_cx = best_kx + f_best_off_x;
                                int pred_cy = best_ky + f_best_off_y;

                                // Pass 1: step=2, subsampled 6x6 Signed-Gradient + Luminance ZNCC; track top 2 separated peaks
                                int p1_cx = pred_cx, p1_cy = pred_cy;
                                float p1_sc = -2.0f;
                                int p2_cx = pred_cx, p2_cy = pred_cy;
                                float p2_sc = -2.0f;

                                for(int dy = -LOCAL_RAD; dy <= LOCAL_RAD; dy += 2) {
                                    int cy_cand = pred_cy + dy;
                                    if( cy_cand < PATCH_R + 1 || cy_cand >= f_ch - PATCH_R - 1 ) continue;
                                    for(int dx = -LOCAL_RAD; dx <= LOCAL_RAD; dx += 2) {
                                        int cx_cand = pred_cx + dx;
                                        if( cx_cand < PATCH_R + 1 || cx_cand >= f_cw - PATCH_R - 1 ) continue;
                                        if( c_imask[cy_cand * f_cw + cx_cand] == 0 ||
                                            c_imask[(cy_cand - PATCH_R) * f_cw + cx_cand - PATCH_R] == 0 ||
                                            c_imask[(cy_cand - PATCH_R) * f_cw + cx_cand + PATCH_R] == 0 ||
                                            c_imask[(cy_cand + PATCH_R) * f_cw + cx_cand - PATCH_R] == 0 ||
                                            c_imask[(cy_cand + PATCH_R) * f_cw + cx_cand + PATCH_R] == 0 ) {
                                            continue;
                                        }
                                        float zncc = evaluatePatchZncc(
                                                t_lum, t_gx, t_gy, f_tw, best_kx, best_ky,
                                                c_lum, c_gx, c_gy, f_cw, cx_cand, cy_cand,
                                                PATCH_R, 2);
                                        float sc = zncc - 0.0004f * (dx * dx + dy * dy);
                                        if( sc > p1_sc ) {
                                            if( Math.abs(cx_cand - p1_cx) > 3 || Math.abs(cy_cand - p1_cy) > 3 ) {
                                                p2_sc = p1_sc;
                                                p2_cx = p1_cx;
                                                p2_cy = p1_cy;
                                            }
                                            p1_sc = sc;
                                            p1_cx = cx_cand;
                                            p1_cy = cy_cand;
                                        }
                                        else if( sc > p2_sc && (Math.abs(cx_cand - p1_cx) > 3 || Math.abs(cy_cand - p1_cy) > 3) ) {
                                            p2_sc = sc;
                                            p2_cx = cx_cand;
                                            p2_cy = cy_cand;
                                        }
                                    }
                                }

                                if( p1_sc < 0.35f ) continue;

                                // Pass 2: Full 11x11 1-px ZNCC refinement around peak 1 (and runner-up peak 2 if competitive)
                                int match_cx = p1_cx, match_cy = p1_cy;
                                float best_p_zncc = -2.0f;
                                float runner_up_zncc = p2_sc;

                                int n_cand_peaks = (p2_sc > p1_sc - 0.14f && p2_sc > 0.35f) ? 2 : 1;
                                for(int pk = 0; pk < n_cand_peaks; pk++) {
                                    int base_cx = (pk == 0) ? p1_cx : p2_cx;
                                    int base_cy = (pk == 0) ? p1_cy : p2_cy;
                                    float local_best = -2.0f;
                                    int local_bx = base_cx, local_by = base_cy;
                                    for(int dy = -2; dy <= 2; dy++) {
                                        int cy_cand = base_cy + dy;
                                        if( cy_cand < PATCH_R + 1 || cy_cand >= f_ch - PATCH_R - 1 ) continue;
                                        int rel_dy = cy_cand - pred_cy;
                                        for(int dx = -2; dx <= 2; dx++) {
                                            int cx_cand = base_cx + dx;
                                            if( cx_cand < PATCH_R + 1 || cx_cand >= f_cw - PATCH_R - 1 ) continue;
                                            if( c_imask[cy_cand * f_cw + cx_cand] == 0 ||
                                                c_imask[(cy_cand - PATCH_R) * f_cw + cx_cand - PATCH_R] == 0 ||
                                                c_imask[(cy_cand - PATCH_R) * f_cw + cx_cand + PATCH_R] == 0 ||
                                                c_imask[(cy_cand + PATCH_R) * f_cw + cx_cand - PATCH_R] == 0 ||
                                                c_imask[(cy_cand + PATCH_R) * f_cw + cx_cand + PATCH_R] == 0 ) {
                                                continue;
                                            }
                                            int rel_dx = cx_cand - pred_cx;
                                            float zncc = evaluatePatchZncc(
                                                    t_lum, t_gx, t_gy, f_tw, best_kx, best_ky,
                                                    c_lum, c_gx, c_gy, f_cw, cx_cand, cy_cand,
                                                    PATCH_R, 1);
                                            float sc = zncc - 0.0004f * (rel_dx * rel_dx + rel_dy * rel_dy);
                                            if( sc > local_best ) {
                                                local_best = sc;
                                                local_bx = cx_cand;
                                                local_by = cy_cand;
                                            }
                                        }
                                    }
                                    if( pk == 0 ) {
                                        best_p_zncc = local_best;
                                        match_cx = local_bx;
                                        match_cy = local_by;
                                    }
                                    else {
                                        if( local_best > best_p_zncc ) {
                                            runner_up_zncc = best_p_zncc;
                                            best_p_zncc = local_best;
                                            match_cx = local_bx;
                                            match_cy = local_by;
                                        }
                                        else if( local_best > runner_up_zncc ) {
                                            runner_up_zncc = local_best;
                                        }
                                    }
                                }

                                // Require strong correlation AND peak uniqueness (rejects repetitive foliage/bricks/windows)
                                if( best_p_zncc >= 0.55f && (best_p_zncc - runner_up_zncc) >= 0.06f ) {
                                    // Full-resolution (1px) coarse-to-fine local refinement using cached L1 canvas window
                                    int full_tx = f_base_px0 + best_kx * DS + DS / 2;
                                    int full_ty = f_base_py0 + best_ky * DS + DS / 2;
                                    int est_full_cx = f_c_win_x0 + match_cx * DS + DS / 2;
                                    int est_full_cy = f_c_win_y0 + match_cy * DS + DS / 2;
                                    int best_fcx = est_full_cx;
                                    int best_fcy = est_full_cy;

                                    if( DS > 1 ) {
                                        final int FR = Math.max(6, DS);
                                        final int f_step = Math.max(2, (2 * FR) / 6);
                                        int max_samples = ((2 * FR) / f_step + 2) * ((2 * FR) / f_step + 2);
                                        int [] ft_patch = new int[max_samples];
                                        long ft_sum = 0, ft_sum2 = 0;
                                        boolean ft_ok = true;
                                        int k_idx = 0;
                                        for(int fy = -FR; fy <= FR && ft_ok; fy += f_step) {
                                            for(int fx = -FR; fx <= FR; fx += f_step) {
                                                int l = sampleProjectedTileLum(f_align_tile_arr, f_align_tile_pixels, bitmap_width, bitmap_height, half_bw, half_bh,
                                                        f_cam_f, f_align_R, f_align_sy, f_align_cy, f_align_sp, f_align_cp,
                                                        panorama_width, panorama_height, full_tx + fx, full_ty + fy, 2);
                                                if( l < 0 ) {
                                                    ft_ok = false;
                                                    break;
                                                }
                                                ft_patch[k_idx++] = l;
                                                ft_sum += l;
                                                ft_sum2 += (long) l * l;
                                            }
                                        }
                                        double ft_var = (k_idx > 0) ? (ft_sum2 - (double) ft_sum * ft_sum / k_idx) : 0.0;
                                        if( ft_ok && k_idx > 0 && ft_var > 16.0 * k_idx ) {
                                            int f_rad = DS + 1;
                                            int win_x0 = Math.max(0, est_full_cx - f_rad - FR);
                                            int win_x1 = Math.min(panorama_width - 1, est_full_cx + f_rad + FR);
                                            int win_y0 = Math.max(0, est_full_cy - f_rad - FR);
                                            int win_y1 = Math.min(panorama_height - 1, est_full_cy + f_rad + FR);
                                            int ww = win_x1 - win_x0 + 1;
                                            int wh = win_y1 - win_y0 + 1;

                                            // Bulk-fetch local canvas window ONCE into L1-cache arrays
                                            short [] fc_win = new short[ww * wh];
                                            int [] win_row_buf = new int[ww];
                                            for(int wy = 0; wy < wh; wy++) {
                                                int sy_row = win_y0 + wy;
                                                IntBuffer f_slab = accum_slabs[sy_row / rows_per_slab].duplicate();
                                                f_slab.position((sy_row % rows_per_slab) * panorama_width + win_x0);
                                                f_slab.get(win_row_buf, 0, ww);
                                                int dst_off = wy * ww;
                                                for(int wx = 0; wx < ww; wx++) {
                                                    int pk = win_row_buf[wx];
                                                    if( (pk & 0xFF000000) == 0 ) {
                                                        fc_win[dst_off + wx] = -1;
                                                    }
                                                    else {
                                                        int r = (pk >>> 16) & 0xFF;
                                                        int g = (pk >>> 8) & 0xFF;
                                                        int b = pk & 0xFF;
                                                        fc_win[dst_off + wx] = (short) ((r * 77 + g * 150 + b * 29) >> 8);
                                                    }
                                                }
                                            }

                                            int stage1_step = Math.max(2, f_rad / 3);
                                            int cur_cx = est_full_cx;
                                            int cur_cy = est_full_cy;
                                            double inv_k = 1.0 / k_idx;
                                            for(int f_pass = 0; f_pass < 2; f_pass++) {
                                                int step_f = (f_pass == 0) ? stage1_step : 1;
                                                int rad_f = (f_pass == 0) ? f_rad : stage1_step;
                                                int search_cx = cur_cx;
                                                int search_cy = cur_cy;
                                                float best_f_sc = -2.0f;
                                                for(int fdy = -rad_f; fdy <= rad_f; fdy += step_f) {
                                                    int ccy = search_cy + fdy;
                                                    if( ccy - FR < win_y0 || ccy + FR > win_y1 ) continue;
                                                    int rel_y = ccy - est_full_cy;
                                                    for(int fdx = -rad_f; fdx <= rad_f; fdx += step_f) {
                                                        int ccx = search_cx + fdx;
                                                        if( ccx - FR < win_x0 || ccx + FR > win_x1 ) continue;
                                                        long fc_sum = 0, fc_sum2 = 0, ftc_sum = 0;
                                                        boolean fc_ok = true;
                                                        int m_i = 0;
                                                        for(int fy = -FR; fy <= FR && fc_ok; fy += f_step) {
                                                            int roff = (ccy + fy - win_y0) * ww + (ccx - win_x0);
                                                            for(int fx = -FR; fx <= FR; fx += f_step) {
                                                                short cl = fc_win[roff + fx];
                                                                if( cl < 0 ) {
                                                                    fc_ok = false;
                                                                    break;
                                                                }
                                                                int tl = ft_patch[m_i++];
                                                                fc_sum += cl;
                                                                fc_sum2 += (long) cl * cl;
                                                                ftc_sum += (long) tl * cl;
                                                            }
                                                        }
                                                        if( !fc_ok ) continue;
                                                        double fc_var = fc_sum2 - (double) fc_sum * fc_sum * inv_k;
                                                        if( fc_var <= 16.0 * k_idx ) continue;
                                                        double f_zncc = (ftc_sum - (double) ft_sum * fc_sum * inv_k) / Math.sqrt(ft_var * fc_var);
                                                        int rel_x = ccx - est_full_cx;
                                                        float f_sc = (float) f_zncc - 0.0002f * (rel_x * rel_x + rel_y * rel_y);
                                                        if( f_sc > best_f_sc ) {
                                                            best_f_sc = f_sc;
                                                            cur_cx = ccx;
                                                            cur_cy = ccy;
                                                        }
                                                    }
                                                }
                                            }
                                            best_fcx = cur_cx;
                                            best_fcy = cur_cy;
                                        }
                                    }

                                    zone_tx[z_idx] = full_tx;
                                    zone_ty[z_idx] = full_ty;
                                    zone_cx[z_idx] = best_fcx;
                                    zone_cy[z_idx] = best_fcy;
                                    zone_score[z_idx] = best_p_zncc;
                                    zone_valid[z_idx] = true;
                                }
                            }
                        });

                        float [] anc_tx = new float[TOTAL_ZONES];
                        float [] anc_ty = new float[TOTAL_ZONES];
                        float [] anc_cx = new float[TOTAL_ZONES];
                        float [] anc_cy = new float[TOTAL_ZONES];
                        float [] anc_w = new float[TOTAL_ZONES];
                        int n_anc = 0;
                        for(int z_idx = 0; z_idx < TOTAL_ZONES; z_idx++) {
                            if( zone_valid[z_idx] ) {
                                anc_tx[n_anc] = zone_tx[z_idx];
                                anc_ty[n_anc] = zone_ty[z_idx];
                                anc_cx[n_anc] = zone_cx[z_idx];
                                anc_cy[n_anc] = zone_cy[z_idx];
                                anc_w[n_anc] = zone_score[z_idx];
                                n_anc++;
                            }
                        }

                        // 4. Confidence-Weighted RANSAC 4-DOF Similarity + Bounded 6-DOF Affine Fit (absorbs wide-angle corner stretch & shear!)
                        boolean [] inlier_flags = new boolean[n_anc];
                        int best_inliers = 0;
                        float best_inlier_weight = 0.0f;
                        float inlier_thresh = Math.max(4.0f, (0.0040f + 0.0045f * wide_factor) * (float) f_pano);
                        float inlier_thresh_sq = inlier_thresh * inlier_thresh;
                        float min_pair_dist_sq = Math.max(24.0f * 24.0f, (0.08f * (float) f_pano) * (0.08f * (float) f_pano));
                        final float MAX_SCALE_DEV = 0.04f + 0.06f * wide_factor; // +/-4% tele up to +/-10% ultrawide FOV tolerance
                        final float MAX_ANISO_DEV = 0.04f + 0.06f * wide_factor; // absorbs high-pitch 1/cos(pitch) stretch on 1x/0.6x
                        final double MAX_ROT_RAD = Math.toRadians(5.0 + 2.5 * wide_factor);

                        if( n_anc >= 3 ) {
                            // Evaluate pure-translation hypotheses from single anchors first (most stable on narrow overlaps)
                            for(int a = 0; a < n_anc; a++) {
                                float h_tx = anc_cx[a] - anc_tx[a];
                                float h_ty = anc_cy[a] - anc_ty[a];
                                int cnt = 0;
                                float w_sum = 0.0f;
                                for(int k = 0; k < n_anc; k++) {
                                    float ex = (anc_tx[k] + h_tx) - anc_cx[k];
                                    float ey = (anc_ty[k] + h_ty) - anc_cy[k];
                                    if( ex * ex + ey * ey <= inlier_thresh_sq ) {
                                        cnt++;
                                        w_sum += anc_w[k];
                                    }
                                }
                                if( cnt > best_inliers || (cnt == best_inliers && w_sum > best_inlier_weight) ) {
                                    best_inliers = cnt;
                                    best_inlier_weight = w_sum;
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
                                    if( scale < (1.0f - MAX_SCALE_DEV) || scale > (1.0f + MAX_SCALE_DEV) || Math.abs(rot_rad) > MAX_ROT_RAD )
                                        continue;

                                    float ax0 = anc_tx[a] - uc_0;
                                    float ay0 = anc_ty[a] - vc_0;
                                    float h_tx = (anc_cx[a] - uc_0) - (h_a * ax0 - h_b * ay0);
                                    float h_ty = (anc_cy[a] - vc_0) - (h_b * ax0 + h_a * ay0);

                                    int cnt = 0;
                                    float w_sum = 0.0f;
                                    for(int k = 0; k < n_anc; k++) {
                                        float kx = anc_tx[k] - uc_0;
                                        float ky = anc_ty[k] - vc_0;
                                        float px_p = uc_0 + h_a * kx - h_b * ky + h_tx;
                                        float py_p = vc_0 + h_b * kx + h_a * ky + h_ty;
                                        float ex = px_p - anc_cx[k];
                                        float ey = py_p - anc_cy[k];
                                        if( ex * ex + ey * ey <= inlier_thresh_sq ) {
                                            cnt++;
                                            w_sum += anc_w[k];
                                        }
                                    }
                                    // Require similarity model to beat pure translation by >= 2 inliers (avoids overfitting collinear points)
                                    if( cnt > best_inliers + 1 && cnt >= 5 ) {
                                        best_inliers = cnt;
                                        best_inlier_weight = w_sum;
                                        sim_a = h_a;
                                        sim_b = h_b;
                                        sim_tx = h_tx;
                                        sim_ty = h_ty;
                                    }
                                }
                            }

                            // Weighted Least-Squares Procrustes refit + optional bounded 6-DOF Affine upgrade over all inliers
                            if( best_inliers >= 3 ) {
                                float mean_tx = 0, mean_ty = 0, mean_cx = 0, mean_cy = 0;
                                float w_tot = 0.0f;
                                int inl_cnt = 0;
                                float inl_min_x = Float.MAX_VALUE, inl_max_x = -Float.MAX_VALUE;
                                float inl_min_y = Float.MAX_VALUE, inl_max_y = -Float.MAX_VALUE;
                                for(int k = 0; k < n_anc; k++) {
                                    float kx = anc_tx[k] - uc_0;
                                    float ky = anc_ty[k] - vc_0;
                                    float px_p = uc_0 + sim_a * kx - sim_b * ky + sim_tx;
                                    float py_p = vc_0 + sim_b * kx + sim_a * ky + sim_ty;
                                    float ex = px_p - anc_cx[k];
                                    float ey = py_p - anc_cy[k];
                                    if( ex * ex + ey * ey <= inlier_thresh_sq ) {
                                        inlier_flags[k] = true;
                                        float wk = anc_w[k];
                                        mean_tx += wk * kx;
                                        mean_ty += wk * ky;
                                        mean_cx += wk * (anc_cx[k] - uc_0);
                                        mean_cy += wk * (anc_cy[k] - vc_0);
                                        w_tot += wk;
                                        if( kx < inl_min_x ) inl_min_x = kx;
                                        if( kx > inl_max_x ) inl_max_x = kx;
                                        if( ky < inl_min_y ) inl_min_y = ky;
                                        if( ky > inl_max_y ) inl_max_y = ky;
                                        inl_cnt++;
                                    }
                                }

                                if( w_tot > 0.0f ) {
                                    mean_tx /= w_tot;
                                    mean_ty /= w_tot;
                                    mean_cx /= w_tot;
                                    mean_cy /= w_tot;

                                    float spread_sq = (inl_max_x - inl_min_x) * (inl_max_x - inl_min_x) +
                                            (inl_max_y - inl_min_y) * (inl_max_y - inl_min_y);
                                    if( inl_cnt >= 5 && spread_sq > min_pair_dist_sq * 2.0f ) {
                                        float s_tt = 0, num_a = 0, num_b = 0;
                                        for(int k = 0; k < n_anc; k++) {
                                            if( !inlier_flags[k] ) continue;
                                            float wk = anc_w[k];
                                            float ptx = (anc_tx[k] - uc_0) - mean_tx;
                                            float pty = (anc_ty[k] - vc_0) - mean_ty;
                                            float pcx = (anc_cx[k] - uc_0) - mean_cx;
                                            float pcy = (anc_cy[k] - vc_0) - mean_cy;
                                            s_tt += wk * (ptx * ptx + pty * pty);
                                            num_a += wk * (ptx * pcx + pty * pcy);
                                            num_b += wk * (ptx * pcy - pty * pcx);
                                        }
                                        if( s_tt > min_pair_dist_sq ) {
                                            float ref_a = num_a / s_tt;
                                            float ref_b = num_b / s_tt;
                                            float sc = (float) Math.sqrt(ref_a * ref_a + ref_b * ref_b);
                                            float ang = (float) Math.atan2(ref_b, ref_a);
                                            if( sc >= (1.0f - MAX_SCALE_DEV) && sc <= (1.0f + MAX_SCALE_DEV) && Math.abs(ang) <= MAX_ROT_RAD ) {
                                                sim_a = ref_a;
                                                sim_b = ref_b;
                                            }
                                        }
                                        sim_tx = mean_cx - (sim_a * mean_tx - sim_b * mean_ty);
                                        sim_ty = mean_cy - (sim_b * mean_tx + sim_a * mean_ty);
                                    }
                                    else {
                                        sim_a = 1.0f;
                                        sim_b = 0.0f;
                                        sim_tx = mean_cx - mean_tx;
                                        sim_ty = mean_cy - mean_ty;
                                    }

                                    // Initialize 2x2 affine matrix from validated 4-DOF similarity
                                    aff_xx = sim_a;
                                    aff_xy = -sim_b;
                                    aff_yx = sim_b;
                                    aff_yy = sim_a;

                                    // Upgrade to bounded 6-DOF Affine when >= 6 well-spread 2D inliers exist
                                    // (fixes wide-angle equirectangular 1/cos(pitch) stretch, focal-length error & corner shear!)
                                    if( inl_cnt >= 6 ) {
                                        float [] aff_out = new float[6];
                                        if( fitBoundedAffine2D(
                                                anc_tx, anc_ty, anc_cx, anc_cy, anc_w, inlier_flags, n_anc,
                                                uc_0, vc_0, aff_xx, aff_xy, aff_yx, aff_yy, sim_tx, sim_ty,
                                                min_pair_dist_sq, MAX_SCALE_DEV, MAX_ANISO_DEV, (float) MAX_ROT_RAD,
                                                aff_out) ) {
                                            aff_xx = aff_out[0];
                                            aff_xy = aff_out[1];
                                            aff_yx = aff_out[2];
                                            aff_yy = aff_out[3];
                                            sim_tx = aff_out[4];
                                            sim_ty = aff_out[5];
                                        }
                                    }

                                    tile_conf = Math.min(1.0f, 0.45f + 0.04f * inl_cnt);

                                    // Save validated RANSAC inliers for fusion with Stage 5 dense post-affine mesh
                                    if( inl_cnt > 0 ) {
                                        saved_inl_cx = new float[inl_cnt];
                                        saved_inl_cy = new float[inl_cnt];
                                        saved_inl_tx = new float[inl_cnt];
                                        saved_inl_ty = new float[inl_cnt];
                                        saved_inl_w = new float[inl_cnt];
                                        int idx_i = 0;
                                        for(int k = 0; k < n_anc; k++) {
                                            if( !inlier_flags[k] ) continue;
                                            saved_inl_cx[idx_i] = anc_cx[k];
                                            saved_inl_cy[idx_i] = anc_cy[k];
                                            saved_inl_tx[idx_i] = anc_tx[k];
                                            saved_inl_ty[idx_i] = anc_ty[k];
                                            saved_inl_w[idx_i] = anc_w[k];
                                            idx_i++;
                                        }
                                        saved_inl_cnt = idx_i;
                                    }
                                }
                            }
                            else if( best_coarse_score >= 0.35f ) {
                                tile_conf = 0.35f;
                            }
                            else {
                                // Ambiguous or featureless overlap (e.g., blank sky): hold neighbor prior cleanly
                                sim_a = 1.0f;
                                sim_b = 0.0f;
                                aff_xx = 1.0f; aff_xy = 0.0f; aff_yx = 0.0f; aff_yy = 1.0f;
                                sim_tx = prior_tx;
                                sim_ty = prior_ty;
                                tile_conf = 0.15f;
                            }
                        }
                        else if( best_coarse_score >= 0.35f ) {
                            tile_conf = 0.35f;
                        }
                        else {
                            sim_a = 1.0f;
                            sim_b = 0.0f;
                            aff_xx = 1.0f; aff_xy = 0.0f; aff_yx = 0.0f; aff_yy = 1.0f;
                            sim_tx = prior_tx;
                            sim_ty = prior_ty;
                            tile_conf = 0.15f;
                        }
                    }
                    else {
                        tile_conf = 0.15f;
                    }
                }
            }

            // Record tile drift & confidence in the 2D grid for neighboring tiles
            placed_tx[grid_r][grid_c] = sim_tx;
            placed_ty[grid_r][grid_c] = sim_ty;
            placed_conf[grid_r][grid_c] = tile_conf;
            placed_grid[grid_r][grid_c] = true;

            // Compute aligned destination bounding box on spherical canvas using 2x2 affine inverse
            final float det = aff_xx * aff_yy - aff_xy * aff_yx;
            final float inv_det = 1.0f / det;
            final float inv_xx = aff_yy * inv_det;
            final float inv_xy = -aff_xy * inv_det;
            final float inv_yx = -aff_yx * inv_det;
            final float inv_yy = aff_xx * inv_det;
            final float uc_aligned = uc_0 + sim_tx;
            final float vc_aligned = vc_0 + sim_ty;

            int margin_expand = Math.max(32, (int) Math.ceil((0.08 + 0.04 * wide_factor) * Math.max(base_px1 - base_px0, base_py1 - base_py0)));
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

            // 5. Post-Affine Multi-Core 21x21 Active Feature-Seeking Elastic Mesh:
            //    - Scans inside every mesh cell to lock directly onto wooden beams, painting frames & corners (zero blind spots!)
            //    - Matches 2D corners/textures via 2D ZNCC + true local-maxima peak gating + sub-pixel parabolic fit
            //    - Matches 1D straight edges (wooden ceiling beams, painting sides, moldings) strictly perpendicular
            //      to the edge normal via bilinear 1D normal-flow ZNCC (no wide-beam main-lobe self-rejection!)
            final float max_local_warp = Math.max(12.0f + 12.0f * wide_factor, (0.008f + 0.024f * wide_factor) * (float) f_pano);
            final int ds_local = Math.max(1, Math.min(8, (int) Math.round(f_pano / 750.0)));
            final int local_r = Math.max(5, Math.min(24, (int) Math.ceil(max_local_warp / ds_local)));
            final float mesh_cell_w = (mesh_px1 - mesh_px0) / (float) (MESH_N - 1);
            final float mesh_cell_h = (mesh_py1 - mesh_py0) / (float) (MESH_N - 1);
            final float mesh_smooth_w = 0.24f - 0.12f * wide_factor;
            final float mesh_damp_w = 0.008f - 0.004f * wide_factor;

            if( step > 0 && tile_conf >= 0.30f && mesh_px1 > mesh_px0 + 64 && mesh_py1 > mesh_py0 + 64 ) {
                final int PR = 5; // 11x11 interior patch
                final int P_PAD = PR + 1; // 13x13 with Sobel border
                final int PW = 2 * P_PAD + 1;
                final int WR = local_r + P_PAD;
                final int WW = 2 * WR + 1;

                final int f_mpx0 = mesh_px0, f_mpx1 = mesh_px1, f_mpy0 = mesh_py0, f_mpy1 = mesh_py1;
                final float f_aff_xx = aff_xx, f_aff_xy = aff_xy, f_aff_yx = aff_yx, f_aff_yy = aff_yy;
                final float f_inv_xx = inv_xx, f_inv_xy = inv_xy, f_inv_yx = inv_yx, f_inv_yy = inv_yy;
                final float f_uc_al = uc_aligned, f_vc_al = vc_aligned;
                final int [] f_m_tile_arr = tile_arr;
                final IntBuffer f_m_tile_pixels = tile_pixels;
                final float [] f_m_R = R;
                final float [] f_m_sy = sin_yaw_tab, f_m_cy = cos_yaw_tab;
                final float [] f_m_sp = sin_pitch_tab, f_m_cp = cos_pitch_tab;
                final float seam_boost_rad = 0.35f * max_tile_radius;
                final int seek_rx = Math.max(0, Math.round(0.38f * mesh_cell_w));
                final int seek_ry = Math.max(0, Math.round(0.38f * mesh_cell_h));

                final AtomicInteger next_node = new AtomicInteger(0);
                int m_workers = (worker_pool != null) ? worker_pool_size : 1;
                runParallel(worker_pool, m_workers, () -> {
                    final short [] tp_lum = new short[PW * PW];
                    final short [] tp_gx = new short[PW * PW];
                    final short [] tp_gy = new short[PW * PW];
                    final short [] cw_lum = new short[WW * WW];
                    final short [] cw_gx = new short[WW * WW];
                    final short [] cw_gy = new short[WW * WW];
                    final byte [] cw_mask = new byte[WW * WW];
                    final byte [] cw_imask = new byte[WW * WW];
                    final int [] row_scratch = new int[(WW - 1) * ds_local + 2];
                    final float [] norm_scores = new float[2 * local_r + 1];
                    final float [] match_out = new float[5];
                    final int [] seek_offs_x = (seek_rx >= 8) ? new int[]{ 0, -seek_rx, seek_rx, -(seek_rx >> 1), (seek_rx >> 1) } : new int[]{ 0 };
                    final int [] seek_offs_y = (seek_ry >= 8) ? new int[]{ 0, -seek_ry, seek_ry, -(seek_ry >> 1), (seek_ry >> 1) } : new int[]{ 0 };

                    while( true ) {
                        int n_idx = next_node.getAndIncrement();
                        if( n_idx >= MESH_NODES ) break;
                        int my = n_idx / MESH_N;
                        int mx = n_idx % MESH_N;
                        int base_gx = Math.round(f_mpx0 + (f_mpx1 - f_mpx0) * (mx / (float) (MESH_N - 1)));
                        int base_gy = Math.round(f_mpy0 + (f_mpy1 - f_mpy0) * (my / (float) (MESH_N - 1)));

                        // Active feature-seeking inside cell (mx, my): pick strongest edge/beam/corner instead of blind blank plaster
                        int gx = base_gx;
                        int gy = base_gy;
                        int best_q_c = 0;
                        int best_grad_score = -1;
                        int min_b = WR * ds_local + 2;
                        int max_bx_c = panorama_width - WR * ds_local - 2;
                        int max_by_c = panorama_height - WR * ds_local - 2;
                        int g_step = Math.max(2, ds_local * 2);

                        for(int oy : seek_offs_y) {
                            int cy_s = base_gy + oy;
                            if( cy_s < min_b || cy_s >= max_by_c ) continue;
                            IntBuffer c_chk = accum_slabs[cy_s / rows_per_slab].duplicate();
                            int c_ro = (cy_s % rows_per_slab) * panorama_width;
                            float ry_s = cy_s - f_vc_al;
                            for(int ox : seek_offs_x) {
                                int cx_s = base_gx + ox;
                                if( cx_s < min_b || cx_s >= max_bx_c ) continue;
                                int q_chk = c_chk.get(c_ro + cx_s) >>> 24;
                                if( q_chk == 0 ) continue;
                                float rx_s = cx_s - f_uc_al;
                                int spx = Math.round(uc_0 + f_inv_xx * rx_s + f_inv_xy * ry_s);
                                int spy = Math.round(vc_0 + f_inv_yx * rx_s + f_inv_yy * ry_s);
                                int lc = sampleProjectedTileLum(f_m_tile_arr, f_m_tile_pixels, bitmap_width, bitmap_height, half_bw, half_bh,
                                        f_cam_f, f_m_R, f_m_sy, f_m_cy, f_m_sp, f_m_cp, panorama_width, panorama_height, spx, spy, 8);
                                if( lc < 0 ) continue;
                                int lx = sampleProjectedTileLum(f_m_tile_arr, f_m_tile_pixels, bitmap_width, bitmap_height, half_bw, half_bh,
                                        f_cam_f, f_m_R, f_m_sy, f_m_cy, f_m_sp, f_m_cp, panorama_width, panorama_height, spx + g_step, spy, 6);
                                int ly = sampleProjectedTileLum(f_m_tile_arr, f_m_tile_pixels, bitmap_width, bitmap_height, half_bw, half_bh,
                                        f_cam_f, f_m_R, f_m_sy, f_m_cy, f_m_sp, f_m_cp, panorama_width, panorama_height, spx, spy + g_step, 6);
                                if( lx < 0 || ly < 0 ) continue;
                                int g_mag = Math.abs(lx - lc) + Math.abs(ly - lc);
                                if( g_mag > best_grad_score ) {
                                    best_grad_score = g_mag;
                                    gx = cx_s;
                                    gy = cy_s;
                                    best_q_c = q_chk;
                                }
                            }
                        }
                        if( best_q_c == 0 ) continue;

                        // Sample 13x13 post-affine tile luminance patch centered at strongest feature (gx, gy)
                        boolean t_ok = true;
                        for(int py_p = -P_PAD; py_p <= P_PAD && t_ok; py_p++) {
                            int cpy = gy + py_p * ds_local;
                            float ry_p = cpy - f_vc_al;
                            int row_off = (py_p + P_PAD) * PW;
                            for(int px_p = -P_PAD; px_p <= P_PAD; px_p++) {
                                int cpx = gx + px_p * ds_local;
                                float rx_p = cpx - f_uc_al;
                                int spx = Math.round(uc_0 + f_inv_xx * rx_p + f_inv_xy * ry_p);
                                int spy = Math.round(vc_0 + f_inv_yx * rx_p + f_inv_yy * ry_p);
                                int l = sampleProjectedTileLum(f_m_tile_arr, f_m_tile_pixels, bitmap_width, bitmap_height, half_bw, half_bh,
                                        f_cam_f, f_m_R, f_m_sy, f_m_cy, f_m_sp, f_m_cp,
                                        panorama_width, panorama_height, spx, spy, 6);
                                if( l < 0 ) {
                                    t_ok = false;
                                    break;
                                }
                                tp_lum[row_off + px_p + P_PAD] = (short) l;
                            }
                        }
                        if( !t_ok ) continue;

                        int m_type = matchLocalStructurePatch(
                                tp_lum, tp_gx, tp_gy, PR, P_PAD, PW,
                                accum_slabs, rows_per_slab, panorama_width, gx, gy, ds_local, local_r,
                                cw_lum, cw_gx, cw_gy, cw_mask, cw_imask, row_scratch, norm_scores,
                                match_out);
                        if( m_type == 0 ) continue;

                        // Strong weight boost right near the seam zone so beams/paintings connect seamlessly
                        float dist_old_n = (best_q_c - 1) * q_to_dist;
                        float dist_new_n = (float) Math.hypot(gx - f_uc_al, gy - f_vc_al);
                        float seam_prox = Math.max(0.0f, 1.0f - Math.abs(dist_old_n - dist_new_n) / Math.max(1.0f, seam_boost_rad));
                        float seam_mult = 1.0f + 2.0f * seam_prox;

                        if( m_type == 2 ) {
                            float dx_px = match_out[0];
                            float dy_px = match_out[1];
                            float score = match_out[2];
                            float res_sx = f_inv_xx * (-dx_px) + f_inv_xy * (-dy_px);
                            float res_sy = f_inv_yx * (-dx_px) + f_inv_yy * (-dy_px);
                            if( Math.hypot(res_sx, res_sy) <= max_local_warp ) {
                                mesh_obs_x[n_idx] = res_sx;
                                mesh_obs_y[n_idx] = res_sy;
                                mesh_obs_w2d[n_idx] = Math.max(0.5f, (score - 0.44f) * 4.5f) * seam_mult;
                            }
                        }
                        else if( m_type == 1 ) {
                            float nx_c = match_out[0];
                            float ny_c = match_out[1];
                            float d_px = match_out[2];
                            float score = match_out[3];
                            float mx_n = f_aff_xx * nx_c + f_aff_yx * ny_c;
                            float my_n = f_aff_xy * nx_c + f_aff_yy * ny_c;
                            float m_len = (float) Math.hypot(mx_n, my_n);
                            if( m_len > 1.0e-3f ) {
                                float nd_src = -d_px / m_len;
                                if( Math.abs(nd_src) <= max_local_warp ) {
                                    mesh_obs_nx[n_idx] = mx_n / m_len;
                                    mesh_obs_ny[n_idx] = my_n / m_len;
                                    mesh_obs_nd[n_idx] = nd_src;
                                    mesh_obs_w1d[n_idx] = Math.max(0.6f, (score - 0.48f) * 4.2f) * seam_mult;
                                }
                            }
                        }
                    }
                });

                // Fuse validated Stage 4 RANSAC Harris inliers into nearest mesh nodes where no stronger 2D match exists
                for(int k = 0; k < saved_inl_cnt; k++) {
                    float rx = saved_inl_cx[k] - uc_aligned;
                    float ry = saved_inl_cy[k] - vc_aligned;
                    float pred_sx = uc_0 + inv_xx * rx + inv_xy * ry;
                    float pred_sy = vc_0 + inv_yx * rx + inv_yy * ry;
                    float res_x = Math.max(-max_local_warp, Math.min(max_local_warp, saved_inl_tx[k] - pred_sx));
                    float res_y = Math.max(-max_local_warp, Math.min(max_local_warp, saved_inl_ty[k] - pred_sy));
                    int mx = Math.max(0, Math.min(MESH_N - 1, Math.round((saved_inl_cx[k] - mesh_px0) * inv_mesh_w)));
                    int my = Math.max(0, Math.min(MESH_N - 1, Math.round((saved_inl_cy[k] - mesh_py0) * inv_mesh_h)));
                    int n_idx = my * MESH_N + mx;
                    float w_inl = Math.max(0.4f, saved_inl_w[k] * 1.4f);
                    if( mesh_obs_w2d[n_idx] < w_inl ) {
                        mesh_obs_x[n_idx] = res_x;
                        mesh_obs_y[n_idx] = res_y;
                        mesh_obs_w2d[n_idx] = w_inl;
                    }
                }

                has_mesh = solveAnisotropicElasticMesh(
                        MESH_N, mesh_obs_x, mesh_obs_y, mesh_obs_w2d,
                        mesh_obs_nx, mesh_obs_ny, mesh_obs_nd, mesh_obs_w1d,
                        mesh_cell_w, mesh_cell_h, max_local_warp, mesh_smooth_w, mesh_damp_w,
                        mesh_dx, mesh_dy);
            }

            // 6. Robust Linear-Light RGB Exposure + White-Balance + Tone-Curve LUT & 5x5 Local Vignetting/HDR Equalization
            float inv_gain_w = (mesh_px1 > mesh_px0) ? ((GAIN_N - 1.0f) / (mesh_px1 - mesh_px0)) : 0.0f;
            float inv_gain_h = (mesh_py1 > mesh_py0) ? ((GAIN_N - 1.0f) / (mesh_py1 - mesh_py0)) : 0.0f;
            if( step > 0 && px1 > px0 && py1 > py0 ) {
                final int GRID_S = 48;
                final int MAX_SAMP = (GRID_S + 2) * (GRID_S + 2);
                float [] s_log_y = new float[MAX_SAMP];
                float [] s_log_r = new float[MAX_SAMP];
                float [] s_log_g = new float[MAX_SAMP];
                float [] s_log_b = new float[MAX_SAMP];
                float [] s_log_lty = new float[MAX_SAMP];
                float [] s_log_lcy = new float[MAX_SAMP];
                float [] s_px = new float[MAX_SAMP];
                float [] s_py = new float[MAX_SAMP];
                int [] s_tr = new int[MAX_SAMP];
                int [] s_tg = new int[MAX_SAMP];
                int [] s_tb = new int[MAX_SAMP];
                float [] s_lcy = new float[MAX_SAMP];
                int g_cnt = 0;

                int step_y = Math.max(1, (py1 - py0) / GRID_S);
                int step_x = Math.max(1, (px1 - px0) / GRID_S);
                for(int py = py0; py <= py1 && g_cnt < MAX_SAMP; py += step_y) {
                    IntBuffer g_slab = accum_slabs[py / rows_per_slab];
                    int roff = (py % rows_per_slab) * panorama_width;
                    int my_0 = 0;
                    float my_frac = 0.0f, imy = 1.0f;
                    if( has_mesh ) {
                        float my_f = Math.max(0.0f, Math.min(MESH_N - 1.001f, (py - mesh_py0) * inv_mesh_h));
                        my_0 = (int) my_f;
                        my_frac = my_f - my_0;
                        imy = 1.0f - my_frac;
                    }
                    for(int px = px0; px <= px1 && g_cnt < MAX_SAMP; px += step_x) {
                        int pk = g_slab.get(roff + px);
                        if( (pk & 0xFF000000) == 0 ) continue;

                        int rc = (pk >>> 16) & 0xFF;
                        int gc = (pk >>> 8) & 0xFF;
                        int bc = pk & 0xFF;
                        // Reject clipped highlights & crushed shadow floor where true exposure ratio is lost
                        if( rc >= 244 || gc >= 244 || bc >= 244 || rc <= 10 || gc <= 10 || bc <= 10 ) continue;

                        float rx = px - uc_aligned;
                        float ry = py - vc_aligned;
                        float spx_f = uc_0 + inv_xx * rx + inv_xy * ry;
                        float spy_f = vc_0 + inv_yx * rx + inv_yy * ry;
                        if( has_mesh ) {
                            float mx_f = Math.max(0.0f, Math.min(MESH_N - 1.001f, (px - mesh_px0) * inv_mesh_w));
                            int mx_0 = (int) mx_f;
                            float mx_frac = mx_f - mx_0;
                            int m_idx = my_0 * MESH_N + mx_0;
                            float imx = 1.0f - mx_frac;
                            spx_f += (mesh_dx[m_idx] * imx + mesh_dx[m_idx + 1] * mx_frac) * imy +
                                     (mesh_dx[m_idx + MESH_N] * imx + mesh_dx[m_idx + MESH_N + 1] * mx_frac) * my_frac;
                            spy_f += (mesh_dy[m_idx] * imx + mesh_dy[m_idx + 1] * mx_frac) * imy +
                                     (mesh_dy[m_idx + MESH_N] * imx + mesh_dy[m_idx + MESH_N + 1] * mx_frac) * my_frac;
                        }
                        int spx = Math.round(spx_f);
                        int spy = Math.round(spy_f);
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
                            int t_idx = by * bitmap_width + bx;
                            int tc = (tile_arr != null) ? tile_arr[t_idx] : tile_pixels.get(t_idx);
                            int rt = (tc >>> 16) & 0xFF;
                            int gt = (tc >>> 8) & 0xFF;
                            int bt = tc & 0xFF;
                            if( rt >= 244 || gt >= 244 || bt >= 244 || rt <= 10 || gt <= 10 || bt <= 10 ) continue;

                            float ltr = SRGB_TO_LIN[rt], ltg = SRGB_TO_LIN[gt], ltb = SRGB_TO_LIN[bt];
                            float lcr = SRGB_TO_LIN[rc], lcg = SRGB_TO_LIN[gc], lcb = SRGB_TO_LIN[bc];
                            float lty = 0.2126f * ltr + 0.7152f * ltg + 0.0722f * ltb;
                            float lcy = 0.2126f * lcr + 0.7152f * lcg + 0.0722f * lcb;
                            if( lty <= 0.012f || lcy <= 0.012f ) continue;

                            s_log_y[g_cnt] = (float) Math.log(lcy / lty);
                            s_log_r[g_cnt] = (float) Math.log(lcr / ltr);
                            s_log_g[g_cnt] = (float) Math.log(lcg / ltg);
                            s_log_b[g_cnt] = (float) Math.log(lcb / ltb);
                            s_log_lty[g_cnt] = (float) Math.log(lty);
                            s_log_lcy[g_cnt] = (float) Math.log(lcy);
                            s_px[g_cnt] = px;
                            s_py[g_cnt] = py;
                            s_tr[g_cnt] = rt;
                            s_tg[g_cnt] = gt;
                            s_tb[g_cnt] = bt;
                            s_lcy[g_cnt] = lcy;
                            g_cnt++;
                        }
                    }
                }

                if( g_cnt >= 25 ) {
                    // Pass 1: Robust median of log luminance ratio rejects moving objects, clouds, and parallax edges
                    float [] sorted_y = Arrays.copyOf(s_log_y, g_cnt);
                    Arrays.sort(sorted_y);
                    float med_log_y = sorted_y[g_cnt / 2];

                    double sum_lr = 0, sum_lg = 0, sum_lb = 0;
                    double sum_x = 0, sum_y = 0, sum_xx = 0, sum_xy = 0;
                    int inl_g = 0;
                    boolean [] g_inl = new boolean[g_cnt];
                    for(int k = 0; k < g_cnt; k++) {
                        if( Math.abs(s_log_y[k] - med_log_y) <= 0.35f ) {
                            g_inl[k] = true;
                            sum_lr += s_log_r[k];
                            sum_lg += s_log_g[k];
                            sum_lb += s_log_b[k];
                            double lx = s_log_lty[k];
                            double ly = s_log_lcy[k];
                            sum_x += lx;
                            sum_y += ly;
                            sum_xx += lx * lx;
                            sum_xy += lx * ly;
                            inl_g++;
                        }
                    }

                    if( inl_g >= 20 ) {
                        float conf_g = Math.min(1.0f, inl_g / 75.0f);

                        // Gentle tone-curve gamma matching for ISP shadow-lift differences when overlap has broad dynamic range
                        float gamma_adj = 1.0f;
                        if( inl_g >= 60 ) {
                            double mx = sum_x / inl_g;
                            double my = sum_y / inl_g;
                            double var_x = (sum_xx / inl_g) - mx * mx;
                            if( var_x > 0.25 ) {
                                double cov_xy = (sum_xy / inl_g) - mx * my;
                                float raw_gamma = (float) (cov_xy / var_x);
                                raw_gamma = Math.max(0.88f, Math.min(1.14f, raw_gamma));
                                gamma_adj = 1.0f + 0.65f * conf_g * (raw_gamma - 1.0f);
                            }
                        }

                        // Re-center RGB gains after gamma_adj so midtones match exactly
                        double mean_lr, mean_lg, mean_lb;
                        if( Math.abs(gamma_adj - 1.0f) > 1.0e-3f ) {
                            double g_adj_r = 0, g_adj_g = 0, g_adj_b = 0;
                            for(int k = 0; k < g_cnt; k++) {
                                if( !g_inl[k] ) continue;
                                g_adj_r += Math.log(SRGB_TO_LIN[s_tr[k]]);
                                g_adj_g += Math.log(SRGB_TO_LIN[s_tg[k]]);
                                g_adj_b += Math.log(SRGB_TO_LIN[s_tb[k]]);
                            }
                            double dg = 1.0 - gamma_adj;
                            mean_lr = (sum_lr + dg * g_adj_r) / inl_g;
                            mean_lg = (sum_lg + dg * g_adj_g) / inl_g;
                            mean_lb = (sum_lb + dg * g_adj_b) / inl_g;
                        }
                        else {
                            mean_lr = sum_lr / inl_g;
                            mean_lg = sum_lg / inl_g;
                            mean_lb = sum_lb / inl_g;
                        }

                        // Full 100% correction (scaled only by sample confidence) up to +/- 2.0 EV linear gain
                        // so tiles metered differently by free-running AE (bright sky vs deep shade) equalize seamlessly
                        float raw_lin_g = Math.max(0.25f, Math.min(4.0f, (float) Math.exp(mean_lg)));
                        float raw_lin_r = (float) Math.exp(mean_lr);
                        float raw_lin_b = (float) Math.exp(mean_lb);
                        // Allow up to +/- 20% linear white-balance correction relative to green
                        raw_lin_r = Math.max(raw_lin_g * 0.80f, Math.min(raw_lin_g * 1.20f, raw_lin_r));
                        raw_lin_b = Math.max(raw_lin_g * 0.80f, Math.min(raw_lin_g * 1.20f, raw_lin_b));

                        float lin_gain_g = (float) Math.exp(conf_g * Math.log(raw_lin_g));
                        float lin_gain_r = (float) Math.exp(conf_g * Math.log(raw_lin_r));
                        float lin_gain_b = (float) Math.exp(conf_g * Math.log(raw_lin_b));

                        if( Math.abs(lin_gain_g - 1.0f) > 0.004f ||
                            Math.abs(lin_gain_r - 1.0f) > 0.004f ||
                            Math.abs(lin_gain_b - 1.0f) > 0.004f ||
                            Math.abs(gamma_adj - 1.0f) > 0.004f ) {
                            buildPhotometricChannelLut(lut_r, lin_gain_r, gamma_adj);
                            buildPhotometricChannelLut(lut_g, lin_gain_g, gamma_adj);
                            buildPhotometricChannelLut(lut_b, lin_gain_b, gamma_adj);
                            apply_lut = true;
                        }

                        // Fit smooth 5x5 local brightness residual field to absorb lens vignetting & per-frame local HDR tone mapping
                        if( inl_g >= 50 ) {
                            float [] res_px = new float[inl_g];
                            float [] res_py = new float[inl_g];
                            float [] res_log = new float[inl_g];
                            double res_sq_sum = 0.0;
                            int ri = 0;
                            for(int k = 0; k < g_cnt; k++) {
                                if( !g_inl[k] ) continue;
                                int mr = apply_lut ? lut_r[s_tr[k]] : s_tr[k];
                                int mg = apply_lut ? lut_g[s_tg[k]] : s_tg[k];
                                int mb = apply_lut ? lut_b[s_tb[k]] : s_tb[k];
                                float mapped_y = 0.2126f * SRGB_TO_LIN[mr] + 0.7152f * SRGB_TO_LIN[mg] + 0.0722f * SRGB_TO_LIN[mb];
                                if( mapped_y <= 0.012f ) continue;
                                // Convert residual linear ratio to approximate sRGB multiplier log (gamma ~ 1/2.2)
                                float log_srgb_res = (float) (Math.log(s_lcy[k] / mapped_y) / 2.2);
                                log_srgb_res = Math.max(-0.14f, Math.min(0.14f, log_srgb_res));
                                res_px[ri] = s_px[k];
                                res_py[ri] = s_py[k];
                                res_log[ri] = log_srgb_res;
                                res_sq_sum += log_srgb_res * log_srgb_res;
                                ri++;
                            }
                            if( ri >= 40 && Math.sqrt(res_sq_sum / ri) > 0.012 ) {
                                float g_sigma_sq = Math.max(40.0f * 40.0f, (0.22f * (float) f_pano) * (0.22f * (float) f_pano));
                                float g_prior_w = 1.2f / g_sigma_sq;
                                for(int gy = 0; gy < GAIN_N; gy++) {
                                    float pos_y = mesh_py0 + (mesh_py1 - mesh_py0) * (gy / (float) (GAIN_N - 1));
                                    for(int gx = 0; gx < GAIN_N; gx++) {
                                        float pos_x = mesh_px0 + (mesh_px1 - mesh_px0) * (gx / (float) (GAIN_N - 1));
                                        float w_sum_g = g_prior_w;
                                        float v_sum_g = 0.0f;
                                        for(int k = 0; k < ri; k++) {
                                            float dx = pos_x - res_px[k];
                                            float dy = pos_y - res_py[k];
                                            float w = 1.0f / (dx * dx + dy * dy + g_sigma_sq);
                                            w_sum_g += w;
                                            v_sum_g += w * res_log[k];
                                        }
                                        float local_mul = (float) Math.exp(v_sum_g / w_sum_g);
                                        local_mul = Math.max(0.86f, Math.min(1.16f, local_mul));
                                        gain_grid_fp[gy * GAIN_N + gx] = Math.round(local_mul * 256.0f);
                                    }
                                }
                                has_gain_grid = true;
                            }
                        }
                    }
                }
            }
            final long tile_aligned_ms = System.currentTimeMillis();

            // 6B. Content-Aware 2D Graph-Cut (Dinic Max-Flow) Optimal Minimum-Energy Seam Routing:
            //     Routes the seam through flat, matching wall/ceiling/sky regions and cleanly AROUND
            //     moving people, wooden ceiling beams, painting frames, and un-warpable depth parallax.
            final int total_rows = py1 - py0 + 1;
            final int row_w = px1 - px0 + 1;
            final int max_bx = bitmap_width - 2;
            final int max_by = bitmap_height - 2;
            final boolean f_apply_lut = apply_lut;
            final boolean f_has_gain_grid = has_gain_grid;
            final float f_inv_gain_w = inv_gain_w, f_inv_gain_h = inv_gain_h;

            final float r0 = R[0], r1 = R[1], r2 = R[2];
            final float r3 = R[3], r4 = R[4], r5 = R[5];
            final float r6 = R[6], r7 = R[7], r8 = R[8];
            final float inv_seam_2hw = 1.0f / (2.0f * seam_half_width);
            final float inv_edge_feather = 1.0f / edge_feather_px;

            final boolean f_has_mesh = has_mesh;
            final float [] f_mesh_dx = mesh_dx;
            final float [] f_mesh_dy = mesh_dy;
            final int f_px0 = px0, f_py0 = py0;
            final int f_mesh_px0 = mesh_px0, f_mesh_py0 = mesh_py0;
            final float f_inv_mesh_w = inv_mesh_w, f_inv_mesh_h = inv_mesh_h;
            final int [] f_tile_arr = tile_arr;
            final IntBuffer f_tile_pixels = tile_pixels;
            final float [] f_sin_yaw = sin_yaw_tab;
            final float [] f_cos_yaw = cos_yaw_tab;
            final float [] f_sin_pitch = sin_pitch_tab;
            final float [] f_cos_pitch = cos_pitch_tab;
            final float inv_half_bw = 1.0f / Math.max(1.0f, half_bw);
            final float inv_half_bh = 1.0f / Math.max(1.0f, half_bh);

            boolean has_seam_sdf = false;
            float [] seam_sdf_arr = null;
            int seam_sw = 0, seam_sh = 0, seam_ds = 1;

            if( step > 0 && row_w >= 48 && total_rows >= 48 ) {
                seam_ds = Math.max(8, Math.min(32, Math.max(row_w, total_rows) / 110));
                seam_sw = (row_w + seam_ds - 1) / seam_ds;
                seam_sh = (total_rows + seam_ds - 1) / seam_ds;
                if( seam_sw >= 6 && seam_sh >= 6 && seam_sw * seam_sh <= 20000 ) {
                    final int f_sw = seam_sw, f_sh = seam_sh, f_sds = seam_ds;
                    final int s_total = f_sw * f_sh;
                    final byte [] s_state = new byte[s_total];
                    final float [] s_cost = new float[s_total];
                    final float [] s_geo = new float[s_total];
                    final int [] s_trgb = new int[s_total];
                    final int [] s_crgb = new int[s_total];
                    final short [] s_tlum = new short[s_total];
                    final short [] s_clum = new short[s_total];
                    final byte [] s_both = new byte[s_total];
                    final float seam_corridor_px = Math.max(seam_half_width * 2.5f, (0.16f + 0.14f * wide_factor) * max_tile_radius);
                    final float edge_safe_margin = edge_feather_px * 1.15f;

                    final AtomicInteger next_sy = new AtomicInteger(0);
                    int s_workers = (f_sh >= 16 && worker_pool != null) ? worker_pool_size : 1;
                    runParallel(worker_pool, s_workers, () -> {
                        int cur_s_idx = -1;
                        IntBuffer cur_s = null;
                        while( true ) {
                            int sy = next_sy.getAndIncrement();
                            if( sy >= f_sh ) break;
                            int py = Math.min(py1, f_py0 + sy * f_sds + (f_sds >> 1));
                            int slab_idx = py / rows_per_slab;
                            if( slab_idx != cur_s_idx ) {
                                cur_s = accum_slabs[slab_idx].duplicate();
                                cur_s_idx = slab_idx;
                            }
                            int slab_row_off = (py % rows_per_slab) * panorama_width;
                            float ry = py - vc_aligned;
                            float ry_sq = ry * ry;
                            float row_src_px_base = uc_0 + inv_xy * ry;
                            float row_src_py_base = vc_0 + inv_yy * ry;

                            int my_0 = 0; float my_frac = 0.0f, imy = 1.0f;
                            if( f_has_mesh ) {
                                float my_f = Math.max(0.0f, Math.min(MESH_N - 1.001f, (py - f_mesh_py0) * f_inv_mesh_h));
                                my_0 = (int) my_f; my_frac = my_f - my_0; imy = 1.0f - my_frac;
                            }
                            int gy_0 = 0; float gy_frac = 0.0f, igy = 1.0f;
                            if( f_has_gain_grid ) {
                                float gy_f = Math.max(0.0f, Math.min(GAIN_N - 1.001f, (py - f_mesh_py0) * f_inv_gain_h));
                                gy_0 = (int) gy_f; gy_frac = gy_f - gy_0; igy = 1.0f - gy_frac;
                            }

                            int dst_ro = sy * f_sw;
                            for(int sx = 0; sx < f_sw; sx++) {
                                int px = Math.min(px1, f_px0 + sx * f_sds + (f_sds >> 1));
                                int u = dst_ro + sx;
                                int pk = cur_s.get(slab_row_off + px);
                                int q_old = pk >>> 24;
                                boolean has_c = (q_old != 0);

                                float rx = px - uc_aligned;
                                float src_px = row_src_px_base + inv_xx * rx;
                                float src_py = row_src_py_base + inv_yx * rx;
                                if( f_has_mesh ) {
                                    float mx_f = Math.max(0.0f, Math.min(MESH_N - 1.001f, (px - f_mesh_px0) * f_inv_mesh_w));
                                    int mx_0 = (int) mx_f;
                                    float mx_frac = mx_f - mx_0;
                                    float imx = 1.0f - mx_frac;
                                    int m_idx = my_0 * MESH_N + mx_0;
                                    src_px += (f_mesh_dx[m_idx] * imx + f_mesh_dx[m_idx + 1] * mx_frac) * imy +
                                              (f_mesh_dx[m_idx + MESH_N] * imx + f_mesh_dx[m_idx + MESH_N + 1] * mx_frac) * my_frac;
                                    src_py += (f_mesh_dy[m_idx] * imx + f_mesh_dy[m_idx + 1] * mx_frac) * imy +
                                              (f_mesh_dy[m_idx + MESH_N] * imx + f_mesh_dy[m_idx + MESH_N + 1] * mx_frac) * my_frac;
                                }

                                boolean has_t = false;
                                int cr = 0, cg = 0, cb = 0;
                                float dist_eff_f = 0.0f;
                                float edge_dist = 0.0f;
                                if( src_px >= 0.0f && src_px < (float) panorama_width && src_py >= 0.0f && src_py < (float) panorama_height ) {
                                    int isx = Math.min(panorama_width - 1, (int) src_px);
                                    float fsx = src_px - isx;
                                    float sy_t = f_sin_yaw[isx] + fsx * (f_sin_yaw[isx + 1] - f_sin_yaw[isx]);
                                    float cy_t = f_cos_yaw[isx] + fsx * (f_cos_yaw[isx + 1] - f_cos_yaw[isx]);
                                    int isy = Math.min(panorama_height - 1, (int) src_py);
                                    float fsy = src_py - isy;
                                    float sp_t = f_sin_pitch[isy] + fsy * (f_sin_pitch[isy + 1] - f_sin_pitch[isy]);
                                    float cp_t = f_cos_pitch[isy] + fsy * (f_cos_pitch[isy + 1] - f_cos_pitch[isy]);
                                    float vwx = sy_t * cp_t;
                                    float vwz = -cy_t * cp_t;
                                    float vlz = r2 * vwx + r5 * sp_t + r8 * vwz;
                                    if( vlz < -1.0e-4f ) {
                                        float inv_z = -f_cam_f / vlz;
                                        float bx = half_bw + (r0 * vwx + r3 * sp_t + r6 * vwz) * inv_z;
                                        float by = half_bh - (r1 * vwx + r4 * sp_t + r7 * vwz) * inv_z;
                                        if( bx >= 0.0f && bx <= max_bx && by >= 0.0f && by <= max_by ) {
                                            has_t = true;
                                            int ix = (int) bx;
                                            int iy = (int) by;
                                            int p_idx = iy * bitmap_width + ix;
                                            int tc = (f_tile_arr != null) ? f_tile_arr[p_idx] : f_tile_pixels.get(p_idx);
                                            cr = (tc >>> 16) & 0xFF;
                                            cg = (tc >>> 8) & 0xFF;
                                            cb = tc & 0xFF;
                                            if( f_apply_lut ) {
                                                cr = lut_r[cr];
                                                cg = lut_g[cg];
                                                cb = lut_b[cb];
                                            }
                                            if( f_has_gain_grid ) {
                                                float gx_f = Math.max(0.0f, Math.min(GAIN_N - 1.001f, (px - f_mesh_px0) * f_inv_gain_w));
                                                int gx_0 = (int) gx_f;
                                                float gx_frac = gx_f - gx_0;
                                                float igx = 1.0f - gx_frac;
                                                int g_idx = gy_0 * GAIN_N + gx_0;
                                                int g_fp = Math.round(
                                                        (gain_grid_fp[g_idx] * igx + gain_grid_fp[g_idx + 1] * gx_frac) * igy +
                                                        (gain_grid_fp[g_idx + GAIN_N] * igx + gain_grid_fp[g_idx + GAIN_N + 1] * gx_frac) * gy_frac);
                                                if( g_fp != 256 ) {
                                                    cr = Math.min(255, (cr * g_fp + 128) >> 8);
                                                    cg = Math.min(255, (cg * g_fp + 128) >> 8);
                                                    cb = Math.min(255, (cb * g_fp + 128) >> 8);
                                                }
                                            }
                                            dist_eff_f = (float) Math.sqrt(rx * rx + ry_sq);
                                            edge_dist = Math.min(Math.min(bx, max_bx - bx), Math.min(by, max_by - by));
                                            if( wide_border_pen > 0.0f ) {
                                                float border_frac = (edge_dist < wide_edge_margin) ? (1.0f - edge_dist * inv_wide_edge_margin) : 0.0f;
                                                float nx_r = (bx - half_bw) * inv_half_bw;
                                                float ny_r = (by - half_bh) * inv_half_bh;
                                                float r_sq = nx_r * nx_r + ny_r * ny_r;
                                                float corner_frac = (r_sq > 0.72f) ? Math.min(1.0f, (r_sq - 0.72f) * (1.0f / 1.15f)) : 0.0f;
                                                float pen_frac = Math.max(border_frac, corner_frac);
                                                if( pen_frac > 0.0f ) {
                                                    dist_eff_f += wide_border_pen * pen_frac * pen_frac;
                                                }
                                            }
                                        }
                                    }
                                }

                                if( !has_c && !has_t ) {
                                    s_state[u] = 0;
                                }
                                else if( has_c && !has_t ) {
                                    s_state[u] = 1;
                                }
                                else if( !has_c ) {
                                    s_state[u] = 2;
                                }
                                else {
                                    s_both[u] = 1;
                                    s_trgb[u] = (cr << 16) | (cg << 8) | cb;
                                    s_crgb[u] = pk & 0xFFFFFF;
                                    s_tlum[u] = (short) ((cr * 77 + cg * 150 + cb * 29) >> 8);
                                    int r_old = (pk >>> 16) & 0xFF;
                                    int g_old = (pk >>> 8) & 0xFF;
                                    int b_old = pk & 0xFF;
                                    s_clum[u] = (short) ((r_old * 77 + g_old * 150 + b_old * 29) >> 8);

                                    float dist_old_f = (q_old - 1) * q_to_dist;
                                    float geo_delta = dist_old_f - dist_eff_f;
                                    if( edge_dist < edge_safe_margin || geo_delta <= -seam_corridor_px ) {
                                        s_state[u] = 1;
                                    }
                                    else if( geo_delta >= seam_corridor_px ) {
                                        s_state[u] = 2;
                                    }
                                    else {
                                        s_state[u] = 3;
                                        s_geo[u] = (geo_delta / seam_corridor_px) * 6.0f;
                                    }
                                }
                            }
                        }
                    });

                    // Evaluate per-cell color + structural-gradient mismatch + flat-surface preference cost
                    for(int sy = 0; sy < f_sh; sy++) {
                        int ro = sy * f_sw;
                        for(int sx = 0; sx < f_sw; sx++) {
                            int u = ro + sx;
                            if( s_both[u] == 0 ) continue;
                            int tr = (s_trgb[u] >>> 16) & 0xFF;
                            int tg = (s_trgb[u] >>> 8) & 0xFF;
                            int tb = s_trgb[u] & 0xFF;
                            int cr_o = (s_crgb[u] >>> 16) & 0xFF;
                            int cg_o = (s_crgb[u] >>> 8) & 0xFF;
                            int cb_o = s_crgb[u] & 0xFF;
                            float rgb_diff = Math.abs(tr - cr_o) + Math.abs(tg - cg_o) + Math.abs(tb - cb_o);

                            float grad_diff = 0.0f;
                            float max_edge = 0.0f;
                            if( sx > 0 && sx < f_sw - 1 && sy > 0 && sy < f_sh - 1 &&
                                s_both[u - 1] != 0 && s_both[u + 1] != 0 &&
                                s_both[u - f_sw] != 0 && s_both[u + f_sw] != 0 ) {
                                int tgx = s_tlum[u + 1] - s_tlum[u - 1];
                                int tgy = s_tlum[u + f_sw] - s_tlum[u - f_sw];
                                int cgx = s_clum[u + 1] - s_clum[u - 1];
                                int cgy = s_clum[u + f_sw] - s_clum[u - f_sw];
                                grad_diff = Math.abs(tgx - cgx) + Math.abs(tgy - cgy);
                                max_edge = Math.max(Math.abs(tgx) + Math.abs(tgy), Math.abs(cgx) + Math.abs(cgy));
                            }
                            s_cost[u] = rgb_diff + 1.8f * grad_diff + 0.25f * max_edge;
                        }
                    }

                    float [] sdf_out = new float[s_total];
                    if( computeGraphCutSeamSdf(f_sw, f_sh, f_sds, s_state, s_cost, s_geo, sdf_out) ) {
                        seam_sdf_arr = sdf_out;
                        has_seam_sdf = true;

                        // 6C. Seam-Crossing Precision Pinning:
                        //     Walks along the EXACT Graph-Cut seam curve; wherever a wooden beam, painting edge,
                        //     or architectural line crosses the seam with any residual offset, pins that exact
                        //     crossing into the 21x21 elastic mesh and re-solves (<0.5 ms) so lines warp smoothly
                        //     through the seam with ZERO abrupt cutting!
                        if( tile_conf >= 0.30f && mesh_px1 > mesh_px0 + 64 && mesh_py1 > mesh_py0 + 64 ) {
                            final int MAX_SEAM_PTS = 56;
                            final int [] sp_x = new int[MAX_SEAM_PTS];
                            final int [] sp_y = new int[MAX_SEAM_PTS];
                            int n_raw_bnd = 0;
                            for(int sy = 1; sy < f_sh - 1; sy++) {
                                int ro = sy * f_sw;
                                for(int sx = 1; sx < f_sw - 1; sx++) {
                                    int u = ro + sx;
                                    if( s_both[u] == 0 || sdf_out[u] < 0.0f ) continue;
                                    if( sdf_out[u - 1] < 0.0f || sdf_out[u + 1] < 0.0f ||
                                        sdf_out[u - f_sw] < 0.0f || sdf_out[u + f_sw] < 0.0f ) {
                                        n_raw_bnd++;
                                    }
                                }
                            }
                            int bnd_stride = Math.max(1, n_raw_bnd / MAX_SEAM_PTS);
                            int n_seam_pts = 0;
                            int seen_bnd = 0;
                            for(int sy = 1; sy < f_sh - 1 && n_seam_pts < MAX_SEAM_PTS; sy++) {
                                int ro = sy * f_sw;
                                for(int sx = 1; sx < f_sw - 1 && n_seam_pts < MAX_SEAM_PTS; sx++) {
                                    int u = ro + sx;
                                    if( s_both[u] == 0 || sdf_out[u] < 0.0f ) continue;
                                    if( sdf_out[u - 1] < 0.0f || sdf_out[u + 1] < 0.0f ||
                                        sdf_out[u - f_sw] < 0.0f || sdf_out[u + f_sw] < 0.0f ) {
                                        if( (seen_bnd % bnd_stride) == 0 ) {
                                            sp_x[n_seam_pts] = Math.min(px1, f_px0 + sx * f_sds + (f_sds >> 1));
                                            sp_y[n_seam_pts] = Math.min(py1, f_py0 + sy * f_sds + (f_sds >> 1));
                                            n_seam_pts++;
                                        }
                                        seen_bnd++;
                                    }
                                }
                            }

                            if( n_seam_pts > 0 ) {
                                final int f_n_sp = n_seam_pts;
                                final int pin_r = Math.min(local_r, Math.max(6, Math.round(max_local_warp * 0.70f / ds_local)));
                                final int PR_S = 5, P_PAD_S = PR_S + 1, PW_S = 2 * P_PAD_S + 1;
                                final int WR_S = pin_r + P_PAD_S, WW_S = 2 * WR_S + 1;
                                final float [] pin_x = new float[f_n_sp];
                                final float [] pin_y = new float[f_n_sp];
                                final float [] pin_nx = new float[f_n_sp];
                                final float [] pin_ny = new float[f_n_sp];
                                final float [] pin_nd = new float[f_n_sp];
                                final float [] pin_w = new float[f_n_sp];
                                final int [] pin_type = new int[f_n_sp];
                                final int [] pin_node = new int[f_n_sp];
                                final float f_aff_xx_s = aff_xx, f_aff_xy_s = aff_xy, f_aff_yx_s = aff_yx, f_aff_yy_s = aff_yy;
                                final float f_inv_xx_s = inv_xx, f_inv_xy_s = inv_xy, f_inv_yx_s = inv_yx, f_inv_yy_s = inv_yy;
                                final float f_uc_al_s = uc_aligned, f_vc_al_s = vc_aligned;
                                final AtomicInteger next_sp = new AtomicInteger(0);
                                int sp_workers = (f_n_sp >= 8 && worker_pool != null) ? worker_pool_size : 1;

                                runParallel(worker_pool, sp_workers, () -> {
                                    final short [] tp_lum = new short[PW_S * PW_S];
                                    final short [] tp_gx = new short[PW_S * PW_S];
                                    final short [] tp_gy = new short[PW_S * PW_S];
                                    final short [] cw_lum = new short[WW_S * WW_S];
                                    final short [] cw_gx = new short[WW_S * WW_S];
                                    final short [] cw_gy = new short[WW_S * WW_S];
                                    final byte [] cw_mask = new byte[WW_S * WW_S];
                                    final byte [] cw_imask = new byte[WW_S * WW_S];
                                    final int [] row_scratch = new int[(WW_S - 1) * ds_local + 2];
                                    final float [] norm_scores = new float[2 * pin_r + 1];
                                    final float [] match_out = new float[5];
                                    int min_b_s = WR_S * ds_local + 2;
                                    int max_bx_s = panorama_width - WR_S * ds_local - 2;
                                    int max_by_s = panorama_height - WR_S * ds_local - 2;

                                    while( true ) {
                                        int si = next_sp.getAndIncrement();
                                        if( si >= f_n_sp ) break;
                                        int gx = sp_x[si];
                                        int gy = sp_y[si];
                                        if( gx < min_b_s || gx >= max_bx_s || gy < min_b_s || gy >= max_by_s ) continue;

                                        // Sample 13x13 tile patch using CURRENT affine + elastic mesh warp
                                        float cur_mx = 0.0f, cur_my = 0.0f;
                                        if( f_has_mesh ) {
                                            float mx_f = Math.max(0.0f, Math.min(MESH_N - 1.001f, (gx - f_mesh_px0) * f_inv_mesh_w));
                                            float my_f = Math.max(0.0f, Math.min(MESH_N - 1.001f, (gy - f_mesh_py0) * f_inv_mesh_h));
                                            int mx0 = (int) mx_f, my0 = (int) my_f;
                                            float mxf = mx_f - mx0, myf = my_f - my0;
                                            float imx = 1.0f - mxf, imy = 1.0f - myf;
                                            int mi = my0 * MESH_N + mx0;
                                            cur_mx = (f_mesh_dx[mi] * imx + f_mesh_dx[mi + 1] * mxf) * imy +
                                                     (f_mesh_dx[mi + MESH_N] * imx + f_mesh_dx[mi + MESH_N + 1] * mxf) * myf;
                                            cur_my = (f_mesh_dy[mi] * imx + f_mesh_dy[mi + 1] * mxf) * imy +
                                                     (f_mesh_dy[mi + MESH_N] * imx + f_mesh_dy[mi + MESH_N + 1] * mxf) * myf;
                                        }

                                        boolean t_ok = true;
                                        for(int py_p = -P_PAD_S; py_p <= P_PAD_S && t_ok; py_p++) {
                                            int cpy = gy + py_p * ds_local;
                                            float ry_p = cpy - f_vc_al_s;
                                            int row_off = (py_p + P_PAD_S) * PW_S;
                                            for(int px_p = -P_PAD_S; px_p <= P_PAD_S; px_p++) {
                                                int cpx = gx + px_p * ds_local;
                                                float rx_p = cpx - f_uc_al_s;
                                                int spx = Math.round(uc_0 + f_inv_xx_s * rx_p + f_inv_xy_s * ry_p + cur_mx);
                                                int spy = Math.round(vc_0 + f_inv_yx_s * rx_p + f_inv_yy_s * ry_p + cur_my);
                                                int l = sampleProjectedTileLum(f_tile_arr, f_tile_pixels, bitmap_width, bitmap_height, half_bw, half_bh,
                                                        f_cam_f, R, f_sin_yaw, f_cos_yaw, f_sin_pitch, f_cos_pitch,
                                                        panorama_width, panorama_height, spx, spy, 6);
                                                if( l < 0 ) {
                                                    t_ok = false;
                                                    break;
                                                }
                                                tp_lum[row_off + px_p + P_PAD_S] = (short) l;
                                            }
                                        }
                                        if( !t_ok ) continue;

                                        int m_type = matchLocalStructurePatch(
                                                tp_lum, tp_gx, tp_gy, PR_S, P_PAD_S, PW_S,
                                                accum_slabs, rows_per_slab, panorama_width, gx, gy, ds_local, pin_r,
                                                cw_lum, cw_gx, cw_gy, cw_mask, cw_imask, row_scratch, norm_scores,
                                                match_out);
                                        if( m_type == 0 ) continue;

                                        int n_mx = Math.max(0, Math.min(MESH_N - 1, Math.round((gx - f_mesh_px0) * f_inv_mesh_w)));
                                        int n_my = Math.max(0, Math.min(MESH_N - 1, Math.round((gy - f_mesh_py0) * f_inv_mesh_h)));
                                        pin_node[si] = n_my * MESH_N + n_mx;

                                        if( m_type == 2 ) {
                                            float dx_px = match_out[0];
                                            float dy_px = match_out[1];
                                            float sc = match_out[2];
                                            if( Math.hypot(dx_px, dy_px) < 0.8f ) continue;
                                            float tot_x = cur_mx + f_inv_xx_s * (-dx_px) + f_inv_xy_s * (-dy_px);
                                            float tot_y = cur_my + f_inv_yx_s * (-dx_px) + f_inv_yy_s * (-dy_px);
                                            if( Math.hypot(tot_x, tot_y) <= max_local_warp ) {
                                                pin_x[si] = tot_x;
                                                pin_y[si] = tot_y;
                                                pin_w[si] = 4.2f + 2.5f * Math.max(0.0f, sc - 0.55f);
                                                pin_type[si] = 2;
                                            }
                                        }
                                        else if( m_type == 1 ) {
                                            float nx_c = match_out[0];
                                            float ny_c = match_out[1];
                                            float d_px = match_out[2];
                                            float sc = match_out[3];
                                            if( Math.abs(d_px) < 0.8f ) continue;
                                            float mx_n = f_aff_xx_s * nx_c + f_aff_yx_s * ny_c;
                                            float my_n = f_aff_xy_s * nx_c + f_aff_yy_s * ny_c;
                                            float m_len = (float) Math.hypot(mx_n, my_n);
                                            if( m_len > 1.0e-3f ) {
                                                float ux = mx_n / m_len, uy = my_n / m_len;
                                                float tot_nd = (ux * cur_mx + uy * cur_my) + (-d_px / m_len);
                                                if( Math.abs(tot_nd) <= max_local_warp ) {
                                                    pin_nx[si] = ux;
                                                    pin_ny[si] = uy;
                                                    pin_nd[si] = tot_nd;
                                                    pin_w[si] = 4.5f + 2.5f * Math.max(0.0f, sc - 0.58f);
                                                    pin_type[si] = 1;
                                                }
                                            }
                                        }
                                    }
                                });

                                int n_pinned = 0;
                                for(int si = 0; si < f_n_sp; si++) {
                                    if( pin_type[si] == 0 ) continue;
                                    int ni = pin_node[si];
                                    if( pin_type[si] == 2 ) {
                                        mesh_obs_x[ni] = pin_x[si];
                                        mesh_obs_y[ni] = pin_y[si];
                                        mesh_obs_w2d[ni] = Math.max(mesh_obs_w2d[ni], pin_w[si]);
                                        n_pinned++;
                                    }
                                    else if( pin_type[si] == 1 ) {
                                        mesh_obs_nx[ni] = pin_nx[si];
                                        mesh_obs_ny[ni] = pin_ny[si];
                                        mesh_obs_nd[ni] = pin_nd[si];
                                        mesh_obs_w1d[ni] = Math.max(mesh_obs_w1d[ni], pin_w[si]);
                                        n_pinned++;
                                    }
                                }
                                if( n_pinned > 0 ) {
                                    has_mesh = solveAnisotropicElasticMesh(
                                            MESH_N, mesh_obs_x, mesh_obs_y, mesh_obs_w2d,
                                            mesh_obs_nx, mesh_obs_ny, mesh_obs_nd, mesh_obs_w1d,
                                            mesh_cell_w, mesh_cell_h, max_local_warp, mesh_smooth_w, mesh_damp_w,
                                            mesh_dx, mesh_dy);
                                }
                            }
                        }
                    }
                }
            }

            // 7. Multi-Core Render Tile i using Content-Aware Graph-Cut Seam (or Voronoi fallback) + Fast Packed-RB Bilinear Resampling
            final boolean f_has_mesh_render = has_mesh;
            final boolean f_has_seam_sdf = has_seam_sdf;
            final float [] f_seam_sdf = seam_sdf_arr;
            final int f_seam_sw = seam_sw, f_seam_sh = seam_sh;
            final float f_inv_seam_ds = 1.0f / Math.max(1, seam_ds);

            final int n_tasks = (total_rows >= 32 && worker_pool != null) ? worker_pool_size : 1;
            final float skip_margin = seam_half_width + q_to_dist;
            final int f_py1 = py1;
            final AtomicInteger next_py = new AtomicInteger(py0);
            final int ROW_BATCH = 32;

            if( total_rows > 0 && row_w > 0 ) {
                runParallel(worker_pool, n_tasks, () -> {
                    final int [] canvas_row = new int[row_w];
                    int cur_slab_idx = -1;
                    IntBuffer worker_slab = null;

                    while( true ) {
                        int y_start = next_py.getAndAdd(ROW_BATCH);
                        if( y_start > f_py1 ) break;
                        int y_end = Math.min(f_py1, y_start + ROW_BATCH - 1);

                        for(int py = y_start; py <= y_end; py++) {
                            float ry = py - vc_aligned;
                            float ry_sq = ry * ry;
                            float row_src_px_base = uc_0 + inv_xy * ry;
                            float row_src_py_base = vc_0 + inv_yy * ry;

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
                            float imy = 1.0f;
                            if( f_has_mesh_render ) {
                                float my_f = Math.max(0.0f, Math.min(MESH_N - 1.001f, (py - f_mesh_py0) * f_inv_mesh_h));
                                my_0 = (int) my_f;
                                my_frac = my_f - my_0;
                                imy = 1.0f - my_frac;
                            }

                            int gy_0 = 0;
                            float gy_frac = 0.0f, igy = 1.0f;
                            if( f_has_gain_grid ) {
                                float gy_f = Math.max(0.0f, Math.min(GAIN_N - 1.001f, (py - f_mesh_py0) * f_inv_gain_h));
                                gy_0 = (int) gy_f;
                                gy_frac = gy_f - gy_0;
                                igy = 1.0f - gy_frac;
                            }

                            int sy_0 = 0, sy_1 = 0;
                            float sy_frac = 0.0f, isy_s = 1.0f;
                            if( f_has_seam_sdf ) {
                                float sy_f = (py - f_py0) * f_inv_seam_ds - 0.5f;
                                if( sy_f < 0.0f ) sy_f = 0.0f;
                                else if( sy_f > f_seam_sh - 1.001f ) sy_f = f_seam_sh - 1.001f;
                                sy_0 = (int) sy_f;
                                sy_1 = Math.min(f_seam_sh - 1, sy_0 + 1);
                                sy_frac = sy_f - sy_0;
                                isy_s = 1.0f - sy_frac;
                            }

                            for(int rx_idx = 0; rx_idx < row_w; rx_idx++) {
                                int px = f_px0 + rx_idx;
                                float rx = px - uc_aligned;
                                float dist_new_sq = rx * rx + ry_sq;

                                int pk = canvas_row[rx_idx];
                                int q_old = pk >>> 24;
                                float dist_old_f = 0.0f;
                                float seam_delta = 0.0f;
                                if( q_old != 0 ) {
                                    dist_old_f = (q_old - 1) * q_to_dist;
                                    if( f_has_seam_sdf ) {
                                        float sx_f = rx_idx * f_inv_seam_ds - 0.5f;
                                        if( sx_f < 0.0f ) sx_f = 0.0f;
                                        else if( sx_f > f_seam_sw - 1.001f ) sx_f = f_seam_sw - 1.001f;
                                        int sx_0 = (int) sx_f;
                                        int sx_1 = Math.min(f_seam_sw - 1, sx_0 + 1);
                                        float sx_frac = sx_f - sx_0;
                                        float isx_s = 1.0f - sx_frac;
                                        int r0_s = sy_0 * f_seam_sw;
                                        int r1_s = sy_1 * f_seam_sw;
                                        seam_delta = (f_seam_sdf[r0_s + sx_0] * isx_s + f_seam_sdf[r0_s + sx_1] * sx_frac) * isy_s +
                                                     (f_seam_sdf[r1_s + sx_0] * isx_s + f_seam_sdf[r1_s + sx_1] * sx_frac) * sy_frac;
                                        if( seam_delta <= -seam_half_width ) {
                                            continue;
                                        }
                                    }
                                    else {
                                        // Fast squared-distance Voronoi skip before Math.sqrt() or projection
                                        float skip_lim = dist_old_f + skip_margin;
                                        if( dist_new_sq >= skip_lim * skip_lim ) {
                                            continue;
                                        }
                                    }
                                }

                                float src_px = row_src_px_base + inv_xx * rx;
                                float src_py = row_src_py_base + inv_yx * rx;

                                if( f_has_mesh_render ) {
                                    float mx_f = Math.max(0.0f, Math.min(MESH_N - 1.001f, (px - f_mesh_px0) * f_inv_mesh_w));
                                    int mx_0 = (int) mx_f;
                                    float mx_frac = mx_f - mx_0;
                                    int m_idx = my_0 * MESH_N + mx_0;
                                    float imx = 1.0f - mx_frac;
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
                                int isx = (int) src_px;
                                if( isx >= panorama_width ) isx = panorama_width - 1;
                                float fsx = src_px - isx;
                                float sy = f_sin_yaw[isx] + fsx * (f_sin_yaw[isx + 1] - f_sin_yaw[isx]);
                                float cy = f_cos_yaw[isx] + fsx * (f_cos_yaw[isx + 1] - f_cos_yaw[isx]);

                                int isy = (int) src_py;
                                if( isy >= panorama_height ) isy = panorama_height - 1;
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
                                int p_idx = iy * bitmap_width + ix;

                                int c00, c10, c01, c11;
                                if( f_tile_arr != null ) {
                                    c00 = f_tile_arr[p_idx];
                                    c10 = f_tile_arr[p_idx + 1];
                                    c01 = f_tile_arr[p_idx + bitmap_width];
                                    c11 = f_tile_arr[p_idx + bitmap_width + 1];
                                }
                                else {
                                    c00 = f_tile_pixels.get(p_idx);
                                    c10 = f_tile_pixels.get(p_idx + 1);
                                    c01 = f_tile_pixels.get(p_idx + bitmap_width);
                                    c11 = f_tile_pixels.get(p_idx + bitmap_width + 1);
                                }

                                // Fast packed-RB separable 2x2 bilinear resampling (4 taps vs 16-tap bicubic)
                                int rgb = bilinearSamplePackedRgb(c00, c10, c01, c11, fx, fy);
                                int cr = (rgb >>> 16) & 0xFF;
                                int cg = (rgb >>> 8) & 0xFF;
                                int cb = rgb & 0xFF;

                                if( f_apply_lut ) {
                                    cr = lut_r[cr];
                                    cg = lut_g[cg];
                                    cb = lut_b[cb];
                                }
                                if( f_has_gain_grid ) {
                                    float gx_f = Math.max(0.0f, Math.min(GAIN_N - 1.001f, (px - f_mesh_px0) * f_inv_gain_w));
                                    int gx_0 = (int) gx_f;
                                    float gx_frac = gx_f - gx_0;
                                    float igx = 1.0f - gx_frac;
                                    int g_idx = gy_0 * GAIN_N + gx_0;
                                    int g_fp = Math.round(
                                            (gain_grid_fp[g_idx] * igx + gain_grid_fp[g_idx + 1] * gx_frac) * igy +
                                            (gain_grid_fp[g_idx + GAIN_N] * igx + gain_grid_fp[g_idx + GAIN_N + 1] * gx_frac) * gy_frac);
                                    if( g_fp != 256 ) {
                                        cr = Math.min(255, (cr * g_fp + 128) >> 8);
                                        cg = Math.min(255, (cg * g_fp + 128) >> 8);
                                        cb = Math.min(255, (cb * g_fp + 128) >> 8);
                                    }
                                }

                                float dist_eff_f = (float) Math.sqrt(dist_new_sq);
                                float edge_dist = Math.min(Math.min(bx, max_bx - bx), Math.min(by, max_by - by));
                                if( wide_border_pen > 0.0f ) {
                                    float border_frac = (edge_dist < wide_edge_margin) ? (1.0f - edge_dist * inv_wide_edge_margin) : 0.0f;
                                    float nx_r = (bx - half_bw) * inv_half_bw;
                                    float ny_r = (by - half_bh) * inv_half_bh;
                                    float r_sq = nx_r * nx_r + ny_r * ny_r;
                                    float corner_frac = (r_sq > 0.72f) ? Math.min(1.0f, (r_sq - 0.72f) * (1.0f / 1.15f)) : 0.0f;
                                    float pen_frac = Math.max(border_frac, corner_frac);
                                    if( pen_frac > 0.0f ) {
                                        dist_eff_f += wide_border_pen * pen_frac * pen_frac;
                                    }
                                }

                                if( q_old == 0 ) {
                                    int q_new = encodeVoronoiDistQ(dist_eff_f, dist_to_q, px, py);
                                    canvas_row[rx_idx] = (q_new << 24) | (cr << 16) | (cg << 8) | cb;
                                    row_dirty = true;
                                }
                                else {
                                    float delta = f_has_seam_sdf ? seam_delta : (dist_old_f - dist_eff_f);
                                    if( delta <= -seam_half_width ) continue;
                                    float edge_guard = (edge_dist < edge_feather_px) ? (edge_dist * inv_edge_feather) : 1.0f;

                                    if( delta >= seam_half_width && edge_guard >= 0.999f ) {
                                        int q_new = encodeVoronoiDistQ(dist_eff_f, dist_to_q, px, py);
                                        canvas_row[rx_idx] = (q_new << 24) | (cr << 16) | (cg << 8) | cb;
                                        row_dirty = true;
                                    }
                                    else {
                                        int r_old = (pk >>> 16) & 0xFF;
                                        int g_old = (pk >>> 8) & 0xFF;
                                        int b_old = pk & 0xFF;

                                        float t = (delta >= seam_half_width)
                                                ? 1.0f
                                                : ((delta + seam_half_width) * inv_seam_2hw);
                                        int cdiff = Math.abs(cr - r_old) + Math.abs(cg - g_old) + Math.abs(cb - b_old);
                                        // Only steepen seam for extreme moving-object mismatches; keep warped architectural lines silky smooth
                                        if( cdiff > 120 && t < 1.0f ) {
                                            float steep = 1.0f + (cdiff - 120) * (1.0f / 120.0f);
                                            t = Math.max(0.0f, Math.min(1.0f, 0.5f + (t - 0.5f) * steep));
                                        }
                                        float alpha = t * t * (3.0f - 2.0f * t) * edge_guard;
                                        int ia = Math.round(alpha * 256.0f);
                                        if( ia <= 0 ) continue;

                                        int out_r = r_old + (((cr - r_old) * ia) >> 8);
                                        int out_g = g_old + (((cg - g_old) * ia) >> 8);
                                        int out_b = b_old + (((cb - b_old) * ia) >> 8);
                                        int q_new = encodeVoronoiDistQ(dist_eff_f, dist_to_q, px, py);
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
                    }
                });
            }

            if( MyDebug.LOG ) {
                long tile_done_ms = System.currentTimeMillis();
                Log.d(TAG, "Super Panorama tile " + (step + 1) + "/" + tile_order.length +
                        " (cap=" + i + " r=" + grid_r + " c=" + grid_c + ")" +
                        " load=" + (tile_loaded_ms - tile_start_ms) + "ms" +
                        " align=" + (tile_aligned_ms - tile_loaded_ms) + "ms" +
                        " render=" + (tile_done_ms - tile_aligned_ms) + "ms" +
                        " conf=" + tile_conf +
                        " (threads=" + n_tasks + ", arrayPath=" + (tile_arr != null) + ")");
            }
        }

        // Release single-tile pixel buffers + trig tables BEFORE cropping & allocating final Bitmap
        //noinspection UnusedAssignment
        tile_arr = null;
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

        if( progress_listener != null ) {
            progress_listener.onProgress("Cropping");
        }
        final long crop_start_ms = System.currentTimeMillis();

        // Multi-core coarse-grid + exact 1-px edge-expanded crop rectangle (~100x faster than single-core 100MP histogram)
        int [] crop_rect = computeSuperPanoramaCropRect(
                accum_slabs, panorama_width, panorama_height, rows_per_slab, crop,
                worker_pool, worker_pool_size);

        // Shut down worker pool now before allocating final_panorama Bitmap
        if( worker_pool != null ) {
            worker_pool.shutdownNow();
            worker_pool = null;
        }

        if( crop_rect == null ) {
            throw new PanoramaProcessorException(PanoramaProcessorException.FAILED_TO_CROP);
        }
        int crop_x0 = crop_rect[0];
        int crop_y0 = crop_rect[1];
        int crop_x1 = crop_rect[2];
        int crop_y1 = crop_rect[3];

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

        if( progress_listener != null ) {
            progress_listener.onProgress("Finalizing");
        }
        final long copy_start_ms = System.currentTimeMillis();

        final int strip_rows = Math.min(64, out_h);
        int [] strip_pixels = new int[out_w * strip_rows];
        int crop_w = crop_x1 - crop_x0 + 1;
        int [] src_row_buf = (downsample > 1) ? new int[crop_w] : null;

        int active_slab = first_used_slab;
        IntBuffer transfer_slab = accum_slabs[active_slab].duplicate();
        for(int y0 = 0; y0 < out_h; y0 += strip_rows) {
            int batch_h = Math.min(strip_rows, out_h - y0);
            for(int dy = 0; dy < batch_h; dy++) {
                int y = y0 + dy;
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
                int dst_off = dy * out_w;
                transfer_slab.position(src_row);
                if( downsample == 1 ) {
                    transfer_slab.get(strip_pixels, dst_off, out_w);
                    for(int x = 0; x < out_w; x++) {
                        int pk = strip_pixels[dst_off + x];
                        strip_pixels[dst_off + x] = ((pk & 0xFF000000) != 0) ? (pk | 0xFF000000) : 0xFF000000;
                    }
                }
                else {
                    transfer_slab.get(src_row_buf, 0, crop_w);
                    for(int x = 0; x < out_w; x++) {
                        int pk = src_row_buf[x * downsample];
                        strip_pixels[dst_off + x] = ((pk & 0xFF000000) != 0) ? (pk | 0xFF000000) : 0xFF000000;
                    }
                }
            }
            final_panorama.setPixels(strip_pixels, 0, out_w, 0, y0, out_w, batch_h);
        }

        // Release all remaining off-heap slabs BEFORE running post-stitch CA removal & gentle denoising
        for(int s = 0; s < num_slabs; s++) {
            accum_slabs[s] = null;
            if( slab_mem[s] != null ) {
                slab_mem[s].close();
                slab_mem[s] = null;
            }
        }

        final long enhance_start_ms = System.currentTimeMillis();
        if( progress_listener != null ) {
            progress_listener.onProgress("Enhancing");
        }
        enhancePanoramaBitmap(final_panorama, worker_pool_size);

        if( MyDebug.LOG ) {
            long done_ms = System.currentTimeMillis();
            Log.d(TAG, "Super Panorama Spherical Map Engine complete: " + out_w + "x" + out_h +
                    " (" + ((long) out_w * out_h / 1_000_000L) + "MP, downsample=" + downsample + ")" +
                    " crop=" + (copy_start_ms - crop_start_ms) + "ms" +
                    " copy=" + (enhance_start_ms - copy_start_ms) + "ms" +
                    " enhance=" + (done_ms - enhance_start_ms) + "ms" +
                    " total=" + (done_ms - render_start_ms) + "ms");
        }
        return final_panorama;
        }
        finally {
            for(int ti = 0; ti < tile_matrices.length; ti++) {
                try {
                    source.releaseTile(ti);
                }
                catch(Throwable ignored) {
                }
            }
            if( worker_pool != null ) {
                worker_pool.shutdownNow();
            }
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

    /** Solves a confidence-weighted 6-DOF 2D Affine transform around (uc_0, vc_0) from well-spread 2D inliers,
     *  rejecting collinear configurations, excessive scale/anisotropy/rotation, or fits that do not strictly
     *  improve weighted RMS residual over the baseline 4-DOF similarity model.
     *  Writes {@code [aff_xx, aff_xy, aff_yx, aff_yy, tx, ty]} into {@code out6} and returns {@code true} on success.
     */
    public static boolean fitBoundedAffine2D(
            float [] anc_tx, float [] anc_ty, float [] anc_cx, float [] anc_cy, float [] anc_w,
            boolean [] inlier_flags, int n_anc,
            float uc_0, float vc_0,
            float base_xx, float base_xy, float base_yx, float base_yy, float base_tx, float base_ty,
            float min_pair_dist_sq, float max_scale_dev, float max_aniso_dev, float max_rot_rad,
            float [] out6) {
        double mean_tx = 0.0, mean_ty = 0.0, mean_cx = 0.0, mean_cy = 0.0, w_tot = 0.0;
        int cnt = 0;
        for(int k = 0; k < n_anc; k++) {
            if( !inlier_flags[k] ) continue;
            double wk = anc_w[k];
            mean_tx += wk * (anc_tx[k] - uc_0);
            mean_ty += wk * (anc_ty[k] - vc_0);
            mean_cx += wk * (anc_cx[k] - uc_0);
            mean_cy += wk * (anc_cy[k] - vc_0);
            w_tot += wk;
            cnt++;
        }
        if( cnt < 6 || w_tot <= 0.0 ) {
            return false;
        }
        mean_tx /= w_tot;
        mean_ty /= w_tot;
        mean_cx /= w_tot;
        mean_cy /= w_tot;

        double s_xx = 0.0, s_yy = 0.0, s_xy = 0.0;
        double c_xx = 0.0, c_yx = 0.0, c_xy = 0.0, c_yy = 0.0;
        double base_err_sq = 0.0;
        for(int k = 0; k < n_anc; k++) {
            if( !inlier_flags[k] ) continue;
            double wk = anc_w[k];
            double kx = anc_tx[k] - uc_0;
            double ky = anc_ty[k] - vc_0;
            double cx = anc_cx[k] - uc_0;
            double cy = anc_cy[k] - vc_0;

            double bex = (base_xx * kx + base_xy * ky + base_tx) - cx;
            double bey = (base_yx * kx + base_yy * ky + base_ty) - cy;
            base_err_sq += wk * (bex * bex + bey * bey);

            double ptx = kx - mean_tx;
            double pty = ky - mean_ty;
            double pcx = cx - mean_cx;
            double pcy = cy - mean_cy;
            s_xx += wk * ptx * ptx;
            s_yy += wk * pty * pty;
            s_xy += wk * ptx * pty;
            c_xx += wk * ptx * pcx;
            c_yx += wk * pty * pcx;
            c_xy += wk * ptx * pcy;
            c_yy += wk * pty * pcy;
        }

        double trace = s_xx + s_yy;
        double det_cov = s_xx * s_yy - s_xy * s_xy;
        // Require non-collinear 2D anchor spread (condition ratio bounded)
        if( trace <= min_pair_dist_sq * w_tot * 0.25 || det_cov <= 0.08 * trace * trace ) {
            return false;
        }

        double a = (s_yy * c_xx - s_xy * c_yx) / det_cov;
        double b = (-s_xy * c_xx + s_xx * c_yx) / det_cov;
        double c = (s_yy * c_xy - s_xy * c_yy) / det_cov;
        double d = (-s_xy * c_xy + s_xx * c_yy) / det_cov;

        double det_a = a * d - b * c;
        if( det_a <= 0.0 ) {
            return false;
        }

        // Exact 2x2 singular values via p = s_max + s_min, q = s_max - s_min
        double p = Math.hypot(a + d, b - c);
        double q = Math.hypot(a - d, b + c);
        double s_max = 0.5 * (p + q);
        double s_min = 0.5 * (p - q);
        double rot = Math.atan2(c - b, a + d);

        if( s_min < (1.0 - max_scale_dev) || s_max > (1.0 + max_scale_dev) ||
            (s_min > 1.0e-4 && (s_max / s_min) > (1.0 + max_aniso_dev)) ||
            Math.abs(rot) > max_rot_rad ) {
            return false;
        }

        double tx = mean_cx - (a * mean_tx + b * mean_ty);
        double ty = mean_cy - (c * mean_tx + d * mean_ty);

        // Require measurable residual improvement over 4-DOF similarity to avoid overfitting noise
        double aff_err_sq = 0.0;
        for(int k = 0; k < n_anc; k++) {
            if( !inlier_flags[k] ) continue;
            double wk = anc_w[k];
            double kx = anc_tx[k] - uc_0;
            double ky = anc_ty[k] - vc_0;
            double ex = (a * kx + b * ky + tx) - (anc_cx[k] - uc_0);
            double ey = (c * kx + d * ky + ty) - (anc_cy[k] - vc_0);
            aff_err_sq += wk * (ex * ex + ey * ey);
        }
        if( aff_err_sq >= base_err_sq * 0.96 ) {
            return false;
        }

        out6[0] = (float) a;
        out6[1] = (float) b;
        out6[2] = (float) c;
        out6[3] = (float) d;
        out6[4] = (float) tx;
        out6[5] = (float) ty;
        return true;
    }

    /** Solves a smooth 2D anisotropic elastic warp mesh combining:
     *   - 2D point constraints (corners, paintings, room features),
     *   - 1D normal-flow constraints (wooden ceiling beams, painting sides, moldings — constrained strictly
     *     perpendicular to the edge so straight lines snap flush without aperture drift),
     *   - Laplacian smoothness (keeps straight architectural lines straight),
     *   - 2-pass IRLS Huber outlier rejection (ignores moving people / isolated false matches), and
     *   - Jacobian fold-over clamping (guarantees strictly invertible warp with zero pinching).
     */
    public static boolean solveAnisotropicElasticMesh(
            int mesh_n,
            float [] obs_x, float [] obs_y, float [] obs_w2d,
            float [] obs_nx, float [] obs_ny, float [] obs_nd, float [] obs_w1d,
            float cell_w, float cell_h, float max_warp,
            float smooth_w, float damp_w,
            float [] out_dx, float [] out_dy) {
        final int n_tot = mesh_n * mesh_n;
        int n_obs = 0;
        for(int k = 0; k < n_tot; k++) {
            if( obs_w2d[k] > 0.0f || obs_w1d[k] > 0.0f ) {
                n_obs++;
            }
        }
        if( n_obs < 2 ) {
            return false;
        }

        Arrays.fill(out_dx, 0.0f);
        Arrays.fill(out_dy, 0.0f);
        float [] irls_scale = new float[n_tot];
        Arrays.fill(irls_scale, 1.0f);
        final float diag_w = 0.25f * smooth_w;
        final float huber = Math.max(4.5f, 0.20f * max_warp);

        for(int pass = 0; pass < 2; pass++) {
            final int n_iters = 64;
            for(int iter = 0; iter < n_iters; iter++) {
                float omega = (iter < n_iters - 8) ? 1.55f : 1.0f;
                for(int my = 0; my < mesh_n; my++) {
                    int ro = my * mesh_n;
                    for(int mx = 0; mx < mesh_n; mx++) {
                        int idx = ro + mx;
                        float w2 = obs_w2d[idx] * irls_scale[idx];
                        float w1 = obs_w1d[idx] * irls_scale[idx];
                        float local_damp = (w2 > 0.0f || w1 > 0.0f) ? (0.12f * damp_w) : damp_w;

                        float axx = local_damp;
                        float axy = 0.0f;
                        float ayy = local_damp;
                        float bx = 0.0f;
                        float by = 0.0f;

                        if( w2 > 0.0f ) {
                            axx += w2;
                            ayy += w2;
                            bx += w2 * obs_x[idx];
                            by += w2 * obs_y[idx];
                        }
                        if( w1 > 0.0f ) {
                            float nx = obs_nx[idx];
                            float ny = obs_ny[idx];
                            float nd = obs_nd[idx];
                            axx += w1 * nx * nx;
                            axy += w1 * nx * ny;
                            ayy += w1 * ny * ny;
                            bx += w1 * nd * nx;
                            by += w1 * nd * ny;
                        }

                        if( mx > 0 ) {
                            int nb = idx - 1;
                            axx += smooth_w; ayy += smooth_w;
                            bx += smooth_w * out_dx[nb]; by += smooth_w * out_dy[nb];
                        }
                        if( mx + 1 < mesh_n ) {
                            int nb = idx + 1;
                            axx += smooth_w; ayy += smooth_w;
                            bx += smooth_w * out_dx[nb]; by += smooth_w * out_dy[nb];
                        }
                        if( my > 0 ) {
                            int nb = idx - mesh_n;
                            axx += smooth_w; ayy += smooth_w;
                            bx += smooth_w * out_dx[nb]; by += smooth_w * out_dy[nb];
                        }
                        if( my + 1 < mesh_n ) {
                            int nb = idx + mesh_n;
                            axx += smooth_w; ayy += smooth_w;
                            bx += smooth_w * out_dx[nb]; by += smooth_w * out_dy[nb];
                        }
                        if( mx > 0 && my > 0 ) {
                            int nb = idx - mesh_n - 1;
                            axx += diag_w; ayy += diag_w;
                            bx += diag_w * out_dx[nb]; by += diag_w * out_dy[nb];
                        }
                        if( mx + 1 < mesh_n && my > 0 ) {
                            int nb = idx - mesh_n + 1;
                            axx += diag_w; ayy += diag_w;
                            bx += diag_w * out_dx[nb]; by += diag_w * out_dy[nb];
                        }
                        if( mx > 0 && my + 1 < mesh_n ) {
                            int nb = idx + mesh_n - 1;
                            axx += diag_w; ayy += diag_w;
                            bx += diag_w * out_dx[nb]; by += diag_w * out_dy[nb];
                        }
                        if( mx + 1 < mesh_n && my + 1 < mesh_n ) {
                            int nb = idx + mesh_n + 1;
                            axx += diag_w; ayy += diag_w;
                            bx += diag_w * out_dx[nb]; by += diag_w * out_dy[nb];
                        }

                        float det = axx * ayy - axy * axy;
                        if( det > 1.0e-8f ) {
                            float inv_d = 1.0f / det;
                            float target_x = (ayy * bx - axy * by) * inv_d;
                            float target_y = (axx * by - axy * bx) * inv_d;
                            float nx_v = out_dx[idx] + omega * (target_x - out_dx[idx]);
                            float ny_v = out_dy[idx] + omega * (target_y - out_dy[idx]);
                            out_dx[idx] = Math.max(-max_warp, Math.min(max_warp, nx_v));
                            out_dy[idx] = Math.max(-max_warp, Math.min(max_warp, ny_v));
                        }
                    }
                }
            }

            if( pass == 0 ) {
                // Reweight inconsistent outliers (e.g. moving people or false repeat matches) via squared Huber decay,
                // while protecting high-priority seam-pinned beam/painting constraints (w >= 3.5) from over-damping
                for(int k = 0; k < n_tot; k++) {
                    if( obs_w2d[k] > 0.0f ) {
                        float err = (float) Math.hypot(out_dx[k] - obs_x[k], out_dy[k] - obs_y[k]);
                        if( err > huber ) {
                            float r = huber / err;
                            float floor_w = (obs_w2d[k] >= 3.5f) ? 0.45f : 0.0f;
                            irls_scale[k] = Math.max(floor_w, r * r);
                        }
                    }
                    else if( obs_w1d[k] > 0.0f ) {
                        float err = Math.abs(obs_nx[k] * out_dx[k] + obs_ny[k] * out_dy[k] - obs_nd[k]);
                        if( err > huber ) {
                            float r = huber / err;
                            float floor_w = (obs_w1d[k] >= 3.5f) ? 0.45f : 0.0f;
                            irls_scale[k] = Math.max(floor_w, r * r);
                        }
                    }
                }
            }
        }

        // Jacobian fold-over guard: clamp adjacent-node warp gradient so mesh stays strictly invertible (det > 0)
        final float max_step_x = Math.max(2.0f, 0.42f * cell_w);
        final float max_step_y = Math.max(2.0f, 0.42f * cell_h);
        for(int sweep = 0; sweep < 16; sweep++) {
            boolean any_clamped = false;
            for(int my = 0; my < mesh_n; my++) {
                int ro = my * mesh_n;
                for(int mx = 0; mx < mesh_n - 1; mx++) {
                    int a = ro + mx, b = a + 1;
                    float dx = out_dx[b] - out_dx[a];
                    if( dx > max_step_x ) {
                        float corr = 0.5f * (dx - max_step_x);
                        out_dx[a] += corr; out_dx[b] -= corr;
                        any_clamped = true;
                    }
                    else if( dx < -max_step_x ) {
                        float corr = 0.5f * (-max_step_x - dx);
                        out_dx[a] -= corr; out_dx[b] += corr;
                        any_clamped = true;
                    }
                    float dy = out_dy[b] - out_dy[a];
                    if( dy > max_step_x ) {
                        float corr = 0.5f * (dy - max_step_x);
                        out_dy[a] += corr; out_dy[b] -= corr;
                        any_clamped = true;
                    }
                    else if( dy < -max_step_x ) {
                        float corr = 0.5f * (-max_step_x - dy);
                        out_dy[a] -= corr; out_dy[b] += corr;
                        any_clamped = true;
                    }
                }
            }
            for(int my = 0; my < mesh_n - 1; my++) {
                int ro = my * mesh_n;
                for(int mx = 0; mx < mesh_n; mx++) {
                    int a = ro + mx, b = a + mesh_n;
                    float dx = out_dx[b] - out_dx[a];
                    if( dx > max_step_y ) {
                        float corr = 0.5f * (dx - max_step_y);
                        out_dx[a] += corr; out_dx[b] -= corr;
                        any_clamped = true;
                    }
                    else if( dx < -max_step_y ) {
                        float corr = 0.5f * (-max_step_y - dx);
                        out_dx[a] -= corr; out_dx[b] += corr;
                        any_clamped = true;
                    }
                    float dy = out_dy[b] - out_dy[a];
                    if( dy > max_step_y ) {
                        float corr = 0.5f * (dy - max_step_y);
                        out_dy[a] += corr; out_dy[b] -= corr;
                        any_clamped = true;
                    }
                    else if( dy < -max_step_y ) {
                        float corr = 0.5f * (-max_step_y - dy);
                        out_dy[a] -= corr; out_dy[b] += corr;
                        any_clamped = true;
                    }
                }
            }
            if( !any_clamped ) break;
        }
        return true;
    }

    /** Computes an exact 2D Graph-Cut (Dinic Max-Flow / Min-Cut) optimal minimum-energy seam over
     *  an arbitrary 2D overlap region (L-shaped corners, island obstacles, moving people, beams)
     *  and converts the resulting optimal partition into a smooth signed distance field (in canvas pixels).
     *  Positive {@code out_sdf} = new tile wins; negative {@code out_sdf} = existing canvas wins.
     */
    public static boolean computeGraphCutSeamSdf(
            int sw, int sh, float seam_ds,
            byte [] cell_state, float [] seam_cost, float [] geo_bias,
            float [] out_sdf) {
        final int n_cells = sw * sh;
        if( sw < 3 || sh < 3 || cell_state.length < n_cells || out_sdf.length < n_cells ) {
            return false;
        }
        boolean has_src = false, has_snk = false, has_corridor = false;
        for(int u = 0; u < n_cells; u++) {
            byte st = cell_state[u];
            if( st == 1 ) has_src = true;
            else if( st == 2 ) has_snk = true;
            else if( st == 3 ) has_corridor = true;
        }
        if( !has_src || !has_snk || !has_corridor ) {
            return false;
        }

        final int SRC = n_cells;
        final int SNK = n_cells + 1;
        final int V = n_cells + 2;
        final int INF = 1_000_000_000;
        final int max_edges = 6 * n_cells + 16;

        final int [] head = new int[V];
        Arrays.fill(head, -1);
        final int [] e_to = new int[max_edges];
        final int [] e_cap = new int[max_edges];
        final int [] e_next = new int[max_edges];
        int e_cnt = 0;

        // Add terminal (SRC/SNK) edges: hard boundaries get INF, corridor cells get gentle geometric tie-breaker
        for(int sy = 0; sy < sh; sy++) {
            int ro = sy * sw;
            for(int sx = 0; sx < sw; sx++) {
                int u = ro + sx;
                byte st = cell_state[u];
                if( st == 0 ) continue;
                if( st == 1 || st == 2 ) {
                    boolean touches_active =
                            (sx > 0 && cell_state[u - 1] != 0 && cell_state[u - 1] != st) ||
                            (sx + 1 < sw && cell_state[u + 1] != 0 && cell_state[u + 1] != st) ||
                            (sy > 0 && cell_state[u - sw] != 0 && cell_state[u - sw] != st) ||
                            (sy + 1 < sh && cell_state[u + sw] != 0 && cell_state[u + sw] != st);
                    if( !touches_active ) continue;
                    int from = (st == 1) ? SRC : u;
                    int to = (st == 1) ? u : SNK;
                    e_to[e_cnt] = to; e_cap[e_cnt] = INF; e_next[e_cnt] = head[from]; head[from] = e_cnt++;
                    e_to[e_cnt] = from; e_cap[e_cnt] = 0; e_next[e_cnt] = head[to]; head[to] = e_cnt++;
                }
                else if( st == 3 ) {
                    int ub = Math.round(geo_bias[u]);
                    if( ub < 0 ) {
                        int cap = Math.min(20, -ub);
                        e_to[e_cnt] = u; e_cap[e_cnt] = cap; e_next[e_cnt] = head[SRC]; head[SRC] = e_cnt++;
                        e_to[e_cnt] = SRC; e_cap[e_cnt] = 0; e_next[e_cnt] = head[u]; head[u] = e_cnt++;
                    }
                    else if( ub > 0 ) {
                        int cap = Math.min(20, ub);
                        e_to[e_cnt] = SNK; e_cap[e_cnt] = cap; e_next[e_cnt] = head[u]; head[u] = e_cnt++;
                        e_to[e_cnt] = u; e_cap[e_cnt] = 0; e_next[e_cnt] = head[SNK]; head[SNK] = e_cnt++;
                    }
                }
            }
        }

        // Add undirected 4-neighbor seam cut edges (symmetric pair of reverse half-edges -> half memory!)
        for(int sy = 0; sy < sh; sy++) {
            int ro = sy * sw;
            for(int sx = 0; sx < sw; sx++) {
                int u = ro + sx;
                byte su = cell_state[u];
                if( su == 0 ) continue;
                if( sx + 1 < sw ) {
                    int v = u + 1;
                    byte sv = cell_state[v];
                    if( sv != 0 && (su == 3 || sv == 3 || su != sv) ) {
                        int w_e = 18 + Math.round(0.5f * (seam_cost[u] + seam_cost[v]));
                        if( w_e > 20000 ) w_e = 20000;
                        e_to[e_cnt] = v; e_cap[e_cnt] = w_e; e_next[e_cnt] = head[u]; head[u] = e_cnt++;
                        e_to[e_cnt] = u; e_cap[e_cnt] = w_e; e_next[e_cnt] = head[v]; head[v] = e_cnt++;
                    }
                }
                if( sy + 1 < sh ) {
                    int v = u + sw;
                    byte sv = cell_state[v];
                    if( sv != 0 && (su == 3 || sv == 3 || su != sv) ) {
                        int w_e = 18 + Math.round(0.5f * (seam_cost[u] + seam_cost[v]));
                        if( w_e > 20000 ) w_e = 20000;
                        e_to[e_cnt] = v; e_cap[e_cnt] = w_e; e_next[e_cnt] = head[u]; head[u] = e_cnt++;
                        e_to[e_cnt] = u; e_cap[e_cnt] = w_e; e_next[e_cnt] = head[v]; head[v] = e_cnt++;
                    }
                }
            }
        }

        // Stackless (iterative) Dinic Max-Flow so StackOverflowError is impossible on any grid size
        final int [] level = new int[V];
        final int [] queue = new int[V];
        final int [] cur = new int[V];
        final int [] st_node = new int[V];
        final int [] st_edge = new int[V];

        for(int round = 0; round < 256; round++) {
            Arrays.fill(level, -1);
            int qh = 0, qt = 0;
            level[SRC] = 0;
            queue[qt++] = SRC;
            while( qh < qt && level[SNK] < 0 ) {
                int u = queue[qh++];
                int next_lvl = level[u] + 1;
                for(int e = head[u]; e != -1; e = e_next[e]) {
                    if( e_cap[e] > 0 ) {
                        int v = e_to[e];
                        if( level[v] < 0 ) {
                            level[v] = next_lvl;
                            queue[qt++] = v;
                        }
                    }
                }
            }
            if( level[SNK] < 0 ) {
                break; // Exact min-cut reached!
            }

            System.arraycopy(head, 0, cur, 0, V);
            while( true ) {
                int top = 0;
                st_node[0] = SRC;
                st_edge[0] = -1;
                boolean found = false;
                while( top >= 0 ) {
                    int u = st_node[top];
                    if( u == SNK ) {
                        found = true;
                        break;
                    }
                    int e = cur[u];
                    while( e != -1 ) {
                        int v = e_to[e];
                        if( e_cap[e] > 0 && level[v] == level[u] + 1 ) {
                            break;
                        }
                        e = e_next[e];
                    }
                    cur[u] = e;
                    if( e != -1 ) {
                        top++;
                        st_node[top] = e_to[e];
                        st_edge[top] = e;
                    }
                    else {
                        level[u] = -1; // dead-end prune
                        top--;
                    }
                }
                if( !found ) {
                    break;
                }
                int bottleneck = INF;
                for(int k = 1; k <= top; k++) {
                    int cap = e_cap[st_edge[k]];
                    if( cap < bottleneck ) bottleneck = cap;
                }
                for(int k = 1; k <= top; k++) {
                    int e = st_edge[k];
                    e_cap[e] -= bottleneck;
                    e_cap[e ^ 1] += bottleneck;
                }
            }
        }

        // Extract exact min-cut partition via final residual BFS from SRC
        final byte [] owner = new byte[n_cells]; // 0 = canvas, 1 = tile, -1 = empty
        Arrays.fill(owner, (byte) 1);
        Arrays.fill(level, 0);
        int qh = 0, qt = 0;
        level[SRC] = 1;
        queue[qt++] = SRC;
        while( qh < qt ) {
            int u = queue[qh++];
            if( u < n_cells ) {
                owner[u] = 0;
            }
            for(int e = head[u]; e != -1; e = e_next[e]) {
                if( e_cap[e] > 0 ) {
                    int v = e_to[e];
                    if( level[v] == 0 ) {
                        level[v] = 1;
                        queue[qt++] = v;
                    }
                }
            }
        }
        for(int u = 0; u < n_cells; u++) {
            byte st = cell_state[u];
            if( st == 0 ) owner[u] = -1;
            else if( st == 1 ) owner[u] = 0;
            else if( st == 2 ) owner[u] = 1;
        }

        // 2-pass Chamfer Euclidean Distance Transform -> smooth signed pixel distance from optimal seam
        final float HUGE_D = 1.0e5f;
        final float [] dist = new float[n_cells];
        final float half_step = 0.5f * seam_ds;
        final float ortho_step = seam_ds;
        final float diag_step = 1.4142135f * seam_ds;
        boolean any_boundary = false;

        for(int sy = 0; sy < sh; sy++) {
            int ro = sy * sw;
            for(int sx = 0; sx < sw; sx++) {
                int u = ro + sx;
                byte o = owner[u];
                if( o < 0 ) {
                    dist[u] = HUGE_D;
                    continue;
                }
                boolean is_bnd =
                        (sx > 0 && owner[u - 1] >= 0 && owner[u - 1] != o) ||
                        (sx + 1 < sw && owner[u + 1] >= 0 && owner[u + 1] != o) ||
                        (sy > 0 && owner[u - sw] >= 0 && owner[u - sw] != o) ||
                        (sy + 1 < sh && owner[u + sw] >= 0 && owner[u + sw] != o);
                if( is_bnd ) {
                    dist[u] = half_step;
                    any_boundary = true;
                }
                else {
                    dist[u] = HUGE_D;
                }
            }
        }
        if( !any_boundary ) {
            return false;
        }

        // Forward Chamfer sweep
        for(int sy = 0; sy < sh; sy++) {
            int ro = sy * sw;
            for(int sx = 0; sx < sw; sx++) {
                int u = ro + sx;
                if( owner[u] < 0 ) continue;
                float d = dist[u];
                if( sx > 0 ) {
                    float c = dist[u - 1] + ortho_step;
                    if( c < d ) d = c;
                }
                if( sy > 0 ) {
                    float c = dist[u - sw] + ortho_step;
                    if( c < d ) d = c;
                    if( sx > 0 ) {
                        float cd = dist[u - sw - 1] + diag_step;
                        if( cd < d ) d = cd;
                    }
                    if( sx + 1 < sw ) {
                        float cd = dist[u - sw + 1] + diag_step;
                        if( cd < d ) d = cd;
                    }
                }
                dist[u] = d;
            }
        }
        // Backward Chamfer sweep
        for(int sy = sh - 1; sy >= 0; sy--) {
            int ro = sy * sw;
            for(int sx = sw - 1; sx >= 0; sx--) {
                int u = ro + sx;
                if( owner[u] < 0 ) continue;
                float d = dist[u];
                if( sx + 1 < sw ) {
                    float c = dist[u + 1] + ortho_step;
                    if( c < d ) d = c;
                }
                if( sy + 1 < sh ) {
                    float c = dist[u + sw] + ortho_step;
                    if( c < d ) d = c;
                    if( sx + 1 < sw ) {
                        float cd = dist[u + sw + 1] + diag_step;
                        if( cd < d ) d = cd;
                    }
                    if( sx > 0 ) {
                        float cd = dist[u + sw - 1] + diag_step;
                        if( cd < d ) d = cd;
                    }
                }
                dist[u] = d;
            }
        }

        // Apply sign (+ tile wins, - canvas wins) and run 1-pass [1,2,1]/4 separable anti-staircase smooth
        final float [] tmp = new float[n_cells];
        for(int u = 0; u < n_cells; u++) {
            out_sdf[u] = (owner[u] == 1) ? dist[u] : -dist[u];
        }
        for(int sy = 0; sy < sh; sy++) {
            int ro = sy * sw;
            for(int sx = 0; sx < sw; sx++) {
                int u = ro + sx;
                if( owner[u] < 0 ) {
                    tmp[u] = out_sdf[u];
                    continue;
                }
                float c = out_sdf[u];
                float l = (sx > 0 && owner[u - 1] >= 0) ? out_sdf[u - 1] : c;
                float r = (sx + 1 < sw && owner[u + 1] >= 0) ? out_sdf[u + 1] : c;
                tmp[u] = 0.25f * l + 0.50f * c + 0.25f * r;
            }
        }
        for(int sy = 0; sy < sh; sy++) {
            int ro = sy * sw;
            for(int sx = 0; sx < sw; sx++) {
                int u = ro + sx;
                if( owner[u] < 0 ) continue;
                float c = tmp[u];
                float up = (sy > 0 && owner[u - sw] >= 0) ? tmp[u - sw] : c;
                float dn = (sy + 1 < sh && owner[u + sw] >= 0) ? tmp[u + sw] : c;
                out_sdf[u] = 0.25f * up + 0.50f * c + 0.25f * dn;
            }
        }
        return true;
    }

    /** Repairs isolated 1-2 px dead-black pinhole artifacts (e.g. from extreme spherical warp corners)
     *  inside an ARGB_8888 strip while leaving real contiguous dark shadows 100% untouched.
     */
    public static void repairPinholeArtifactsStrip(int [] pixels, int width, int total_rows, int y_start, int y_end) {
        final int r0 = Math.max(1, y_start);
        final int r1 = Math.min(total_rows - 1, y_end);
        for(int y = r0; y < r1; y++) {
            final int row_off = y * width;
            for(int x = 1; x < width - 1; x++) {
                final int idx = row_off + x;
                final int p = pixels[idx];
                if( ((p >>> 16) & 0xFF) > 2 || ((p >>> 8) & 0xFF) > 2 || (p & 0xFF) > 2 ) {
                    continue;
                }
                final int pL = pixels[idx - 1];
                final int pR = pixels[idx + 1];
                final int pU = pixels[idx - width];
                final int pD = pixels[idx + width];
                int sum_r = 0, sum_g = 0, sum_b = 0, bright_cnt = 0;
                for(int k = 0; k < 4; k++) {
                    int pn = (k == 0) ? pL : (k == 1) ? pR : (k == 2) ? pU : pD;
                    int nr = (pn >>> 16) & 0xFF;
                    int ng = (pn >>> 8) & 0xFF;
                    int nb = pn & 0xFF;
                    int ny = (77 * nr + 150 * ng + 29 * nb) >> 8;
                    if( ny >= 24 ) {
                        sum_r += nr;
                        sum_g += ng;
                        sum_b += nb;
                        bright_cnt++;
                    }
                }
                if( bright_cnt >= 3 ) {
                    int out_r = (sum_r + (bright_cnt >> 1)) / bright_cnt;
                    int out_g = (sum_g + (bright_cnt >> 1)) / bright_cnt;
                    int out_b = (sum_b + (bright_cnt >> 1)) / bright_cnt;
                    pixels[idx] = 0xFF000000 | (out_r << 16) | (out_g << 8) | out_b;
                }
            }
        }
    }

    // Precomputed Gaussian range LUTs (0..256 scale) for strong yet detail-preserving YCbCr denoising
    private static final int [] DENOISE_LUT_LUMA_MID = buildGaussianLut(14.5);
    private static final int [] DENOISE_LUT_LUMA_SHAD = buildGaussianLut(21.0);
    private static final int [] DENOISE_LUT_CHROMA_Y = buildGaussianLut(28.0);
    private static final int [] DENOISE_LUT_CHROMA_C = buildGaussianLut(68.0);

    private static int [] buildGaussianLut(double sigma) {
        int [] lut = new int[512];
        double inv_2s2 = 1.0 / (2.0 * sigma * sigma);
        for(int d = 0; d < lut.length; d++) {
            lut[d] = (int) Math.round(256.0 * Math.exp(-(d * d) * inv_2s2));
        }
        return lut;
    }

    /** Edge-guided lateral & axial Chromatic Aberration (CA) removal on an ARGB_8888 pixel strip.
     *  Along high-contrast luminance boundaries, real CA-free optical blur keeps (R-G) and (B-G) strictly
     *  inside the convex hull of the two homogeneous sides; chromatic dispersion causes color-difference
     *  overshoot (purple/magenta, green/yellow, red/cyan fringes). Pulling only out-of-hull overshoot back
     *  toward the neighboring sides' color-difference range while preserving exact luminance Y removes CA
     *  cleanly without desaturating real colored objects or softening edges.
     */
    public static void removeChromaticAberrationStrip(int [] src, int [] dst, byte [] y_buf,
                                                      int width, int total_rows, int y_start, int y_end) {
        for(int y = y_start; y < y_end; y++) {
            final int row_off = y * width;
            if( y < 3 || y >= total_rows - 3 ) {
                System.arraycopy(src, row_off, dst, row_off, width);
                continue;
            }
            dst[row_off] = src[row_off];
            dst[row_off + 1] = src[row_off + 1];
            dst[row_off + 2] = src[row_off + 2];
            dst[row_off + width - 3] = src[row_off + width - 3];
            dst[row_off + width - 2] = src[row_off + width - 2];
            dst[row_off + width - 1] = src[row_off + width - 1];

            final int w2 = width << 1;
            for(int x = 3; x < width - 3; x++) {
                final int idx = row_off + x;
                final int gx1 = (y_buf[idx + 1] & 0xFF) - (y_buf[idx - 1] & 0xFF);
                final int gy1 = (y_buf[idx + width] & 0xFF) - (y_buf[idx - width] & 0xFF);
                final int gx2 = (y_buf[idx + 2] & 0xFF) - (y_buf[idx - 2] & 0xFF);
                final int gy2 = (y_buf[idx + w2] & 0xFF) - (y_buf[idx - w2] & 0xFF);

                final int agx1 = Math.abs(gx1);
                final int agy1 = Math.abs(gy1);
                final int agx2 = Math.abs(gx2);
                final int agy2 = Math.abs(gy2);
                final int max_g = Math.max(Math.max(agx1, agy1), Math.max(agx2, agy2));
                if( max_g < 28 ) {
                    dst[idx] = src[idx];
                    continue;
                }

                // Quantize edge normal to nearest principal axis (horizontal, vertical, or +-45 deg diagonal)
                final int gx = gx1 + gx2;
                final int gy = gy1 + gy2;
                final int agx = Math.abs(gx);
                final int agy = Math.abs(gy);
                final int step_off;
                if( agx >= (agy << 1) ) {
                    step_off = 1;
                }
                else if( agy >= (agx << 1) ) {
                    step_off = width;
                }
                else if( (gx ^ gy) >= 0 ) {
                    step_off = width + 1;
                }
                else {
                    step_off = width - 1;
                }

                // Pick the flatter (lower gradient) homogeneous reference pixel on each side at +-2..+-3 px
                final int iA1 = idx - step_off;
                final int iA2 = iA1 - step_off;
                final int iA3 = iA2 - step_off;
                final int gA2 = Math.abs((y_buf[iA1] & 0xFF) - (y_buf[iA2] & 0xFF));
                final int gA3 = Math.abs((y_buf[iA2] & 0xFF) - (y_buf[iA3] & 0xFF));
                final int iA = (gA3 <= gA2) ? iA3 : iA2;

                final int iB1 = idx + step_off;
                final int iB2 = iB1 + step_off;
                final int iB3 = iB2 + step_off;
                final int gB2 = Math.abs((y_buf[iB1] & 0xFF) - (y_buf[iB2] & 0xFF));
                final int gB3 = Math.abs((y_buf[iB2] & 0xFF) - (y_buf[iB3] & 0xFF));
                final int iB = (gB3 <= gB2) ? iB3 : iB2;

                final int yc = y_buf[idx] & 0xFF;
                final int yA = y_buf[iA] & 0xFF;
                final int yB = y_buf[iB] & 0xFF;
                final int side_contrast = Math.abs(yA - yB);
                final boolean dark_backlit_twig = (Math.max(yA, yB) >= 145) && (Math.min(yA, yB) - yc >= 42);
                if( side_contrast < 30 && !dark_backlit_twig ) {
                    dst[idx] = src[idx];
                    continue;
                }

                final int p0 = src[idx];
                final int r0 = (p0 >>> 16) & 0xFF;
                final int g0 = (p0 >>> 8) & 0xFF;
                final int b0 = p0 & 0xFF;
                final int dr0 = r0 - g0;
                final int db0 = b0 - g0;

                final int pA = src[iA];
                final int gA = (pA >>> 8) & 0xFF;
                final int drA = ((pA >>> 16) & 0xFF) - gA;
                final int dbA = (pA & 0xFF) - gA;

                final int pB = src[iB];
                final int gB = (pB >>> 8) & 0xFF;
                final int drB = ((pB >>> 16) & 0xFF) - gB;
                final int dbB = (pB & 0xFF) - gB;

                int min_dr = Math.min(drA, drB);
                int max_dr = Math.max(drA, drB);
                int min_db = Math.min(dbA, dbB);
                int max_db = Math.max(dbA, dbB);
                if( dark_backlit_twig ) {
                    if( min_dr > 0 ) min_dr = 0;
                    if( max_dr < 0 ) max_dr = 0;
                    if( min_db > 0 ) min_db = 0;
                    if( max_db < 0 ) max_db = 0;
                }

                final int dr_clamped = Math.max(min_dr - 3, Math.min(max_dr + 3, dr0));
                final int db_clamped = Math.max(min_db - 3, Math.min(max_db + 3, db0));
                if( dr_clamped == dr0 && db_clamped == db0 ) {
                    dst[idx] = p0;
                    continue;
                }

                final int eff_contrast = Math.max(max_g, side_contrast);
                final int alpha = Math.min(230, ((eff_contrast - 28) * 230) / 48);
                final int dr_new = dr0 + (((dr_clamped - dr0) * alpha + 128) >> 8);
                final int db_new = db0 + (((db_clamped - db0) * alpha + 128) >> 8);

                // Reconstruct RGB while keeping exact BT.601 luminance Y unchanged (zero softening)
                final int y_scaled = 77 * r0 + 150 * g0 + 29 * b0;
                int g_new = (y_scaled - 77 * dr_new - 29 * db_new + 128) >> 8;
                int r_new = g_new + dr_new;
                int b_new = g_new + db_new;
                if( r_new < 0 ) r_new = 0; else if( r_new > 255 ) r_new = 255;
                if( g_new < 0 ) g_new = 0; else if( g_new > 255 ) g_new = 255;
                if( b_new < 0 ) b_new = 0; else if( b_new > 255 ) b_new = 255;
                dst[idx] = 0xFF000000 | (r_new << 16) | (g_new << 8) | b_new;
            }
        }
    }

    /** High-quality edge-preserving YCbCr denoiser on an ARGB_8888 pixel strip:
     *  - Chroma (Cb/Cr): 21-tap radius-3 isotropic joint bilateral filter guided by luminance edges
     *    (sigma_y=28, sigma_c=68, 92% midtones / 98% shadows), wiping out wide shadow & sky color blotches
     *    with zero color bleeding across edges.
     *  - Luminance (Y): 13-tap 5x5 diamond shadow-adaptive bilateral filter (sigma=14.5 midtones / 21 shadows,
     *    67..88% blend, delta cap <= 15..22), cleanly smoothing ISO grain while keeping sharp edges razor crisp.
     */
    public static void denoiseStripGentle(int [] src, int [] dst, byte [] y_buf, byte [] cb_buf, byte [] cr_buf,
                                          int width, int total_rows, int y_start, int y_end, int dst_row_offset) {
        final int [] lut_ly_mid = DENOISE_LUT_LUMA_MID;
        final int [] lut_ly_shad = DENOISE_LUT_LUMA_SHAD;
        final int [] lut_cy = DENOISE_LUT_CHROMA_Y;
        final int [] lut_cc = DENOISE_LUT_CHROMA_C;
        final int w2 = width << 1;
        final int w3 = width * 3;

        for(int y = y_start; y < y_end; y++) {
            final int src_row = y * width;
            final int dst_row = (y - dst_row_offset) * width;
            if( y < 3 || y >= total_rows - 3 ) {
                System.arraycopy(src, src_row, dst, dst_row, width);
                continue;
            }
            dst[dst_row] = src[src_row];
            dst[dst_row + 1] = src[src_row + 1];
            dst[dst_row + 2] = src[src_row + 2];
            dst[dst_row + width - 3] = src[src_row + width - 3];
            dst[dst_row + width - 2] = src[src_row + width - 2];
            dst[dst_row + width - 1] = src[src_row + width - 1];

            for(int x = 3; x < width - 3; x++) {
                final int idx = src_row + x;
                final int y0 = y_buf[idx] & 0xFF;
                final int cb0 = cb_buf[idx];
                final int cr0 = cr_buf[idx];
                final int [] lut_ly = (y0 < 96) ? lut_ly_shad : lut_ly_mid;

                // Center pixel weights (luma 256, chroma 220 so noisy center doesn't dominate chroma average)
                int yw_sum = 256;
                int y_sum = y0 << 8;
                int cw_sum = 220;
                int cb_sum = cb0 * 220;
                int cr_sum = cr0 * 220;

                // 4 cardinal r=1 neighbors (weight 220): luma + chroma
                for(int k = 0; k < 4; k++) {
                    final int n = (k == 0) ? (idx - 1) : (k == 1) ? (idx + 1) : (k == 2) ? (idx - width) : (idx + width);
                    final int yn = y_buf[n] & 0xFF;
                    final int cbn = cb_buf[n];
                    final int crn = cr_buf[n];
                    final int ady = Math.abs(yn - y0);
                    final int wl = (220 * lut_ly[ady]) >> 8;
                    yw_sum += wl;
                    y_sum += wl * yn;

                    final int adc = Math.abs(cbn - cb0) + Math.abs(crn - cr0);
                    final int wc = (220 * ((lut_cy[ady] * lut_cc[adc]) >> 8)) >> 8;
                    cw_sum += wc;
                    cb_sum += wc * cbn;
                    cr_sum += wc * crn;
                }

                // 4 diagonal r=1 neighbors (luma 176, chroma 192): luma + chroma
                for(int k = 0; k < 4; k++) {
                    final int n = (k == 0) ? (idx - width - 1) : (k == 1) ? (idx - width + 1) : (k == 2) ? (idx + width - 1) : (idx + width + 1);
                    final int yn = y_buf[n] & 0xFF;
                    final int cbn = cb_buf[n];
                    final int crn = cr_buf[n];
                    final int ady = Math.abs(yn - y0);
                    final int wl = (176 * lut_ly[ady]) >> 8;
                    yw_sum += wl;
                    y_sum += wl * yn;

                    final int adc = Math.abs(cbn - cb0) + Math.abs(crn - cr0);
                    final int wc = (192 * ((lut_cy[ady] * lut_cc[adc]) >> 8)) >> 8;
                    cw_sum += wc;
                    cb_sum += wc * cbn;
                    cr_sum += wc * crn;
                }

                // 4 cardinal r=2 neighbors (luma 120, chroma 168): smooths 2px demosaiced grain
                for(int k = 0; k < 4; k++) {
                    final int n = (k == 0) ? (idx - 2) : (k == 1) ? (idx + 2) : (k == 2) ? (idx - w2) : (idx + w2);
                    final int yn = y_buf[n] & 0xFF;
                    final int cbn = cb_buf[n];
                    final int crn = cr_buf[n];
                    final int ady = Math.abs(yn - y0);
                    final int wl = (120 * lut_ly[ady]) >> 8;
                    yw_sum += wl;
                    y_sum += wl * yn;

                    final int adc = Math.abs(cbn - cb0) + Math.abs(crn - cr0);
                    final int wc = (168 * ((lut_cy[ady] * lut_cc[adc]) >> 8)) >> 8;
                    cw_sum += wc;
                    cb_sum += wc * cbn;
                    cr_sum += wc * crn;
                }

                // 4 diagonal r=2 neighbors (weight 144): chroma only (isotropic 5x5 footprint)
                for(int k = 0; k < 4; k++) {
                    final int n = (k == 0) ? (idx - w2 - 2) : (k == 1) ? (idx - w2 + 2) : (k == 2) ? (idx + w2 - 2) : (idx + w2 + 2);
                    final int yn = y_buf[n] & 0xFF;
                    final int cbn = cb_buf[n];
                    final int crn = cr_buf[n];
                    final int ady = Math.abs(yn - y0);
                    final int adc = Math.abs(cbn - cb0) + Math.abs(crn - cr0);
                    final int wc = (144 * ((lut_cy[ady] * lut_cc[adc]) >> 8)) >> 8;
                    cw_sum += wc;
                    cb_sum += wc * cbn;
                    cr_sum += wc * crn;
                }

                // 4 outer cardinal r=3 neighbors (weight 120): chroma only (wipes out wide shadow/sky color blotches)
                for(int k = 0; k < 4; k++) {
                    final int n = (k == 0) ? (idx - 3) : (k == 1) ? (idx + 3) : (k == 2) ? (idx - w3) : (idx + w3);
                    final int yn = y_buf[n] & 0xFF;
                    final int cbn = cb_buf[n];
                    final int crn = cr_buf[n];
                    final int ady = Math.abs(yn - y0);
                    final int adc = Math.abs(cbn - cb0) + Math.abs(crn - cr0);
                    final int wc = (120 * ((lut_cy[ady] * lut_cc[adc]) >> 8)) >> 8;
                    cw_sum += wc;
                    cb_sum += wc * cbn;
                    cr_sum += wc * crn;
                }

                // Stronger, shadow-adaptive luminance delta (67% midtones/highlights, up to 88% deep shadows)
                final int y_filt = (y_sum + (yw_sum >> 1)) / yw_sum;
                final int dy_raw = y_filt - y0;
                final int luma_str = (y0 >= 112) ? 172 : (224 - ((y0 * 52) / 112));
                int dy = (dy_raw * luma_str + (dy_raw >= 0 ? 128 : -128)) / 256;
                final int dy_cap = (y0 < 96) ? 22 : 15;
                if( dy > dy_cap ) dy = dy_cap;
                else if( dy < -dy_cap ) dy = -dy_cap;

                // Strong edge-preserving chroma delta (92% midtones, 98% shadows)
                final int cb_filt = (cb_sum >= 0) ? ((cb_sum + (cw_sum >> 1)) / cw_sum) : ((cb_sum - (cw_sum >> 1)) / cw_sum);
                final int cr_filt = (cr_sum >= 0) ? ((cr_sum + (cw_sum >> 1)) / cw_sum) : ((cr_sum - (cw_sum >> 1)) / cw_sum);
                final int chroma_str = (y0 < 112) ? 250 : 236;
                final int dcb = ((cb_filt - cb0) * chroma_str) / 256;
                final int dcr = ((cr_filt - cr0) * chroma_str) / 256;

                final int p0 = src[idx];
                if( dy == 0 && dcb == 0 && dcr == 0 ) {
                    dst[dst_row + x] = p0;
                }
                else {
                    int r = ((p0 >>> 16) & 0xFF) + dy + ((359 * dcr + 128) >> 8);
                    int g = ((p0 >>> 8) & 0xFF) + dy - ((88 * dcb + 183 * dcr + 128) >> 8);
                    int b = (p0 & 0xFF) + dy + ((454 * dcb + 128) >> 8);
                    if( r < 0 ) r = 0; else if( r > 255 ) r = 255;
                    if( g < 0 ) g = 0; else if( g > 255 ) g = 255;
                    if( b < 0 ) b = 0; else if( b > 255 ) b = 255;
                    dst[dst_row + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
                }
            }
        }
    }

    /** Applies multi-core pinhole cleanup + edge-guided Chromatic Aberration removal + strong
     *  edge-preserving YCbCr denoising in-place on a panorama Bitmap using compact row-striped scratch buffers.
     */
    public static void enhancePanoramaBitmap(final Bitmap bitmap, final int num_threads) {
        if( bitmap == null || !bitmap.isMutable() ) {
            return;
        }
        final int width = bitmap.getWidth();
        final int height = bitmap.getHeight();
        if( width < 12 || height < 12 ) {
            return;
        }

        // Halo of 6 rows above & below each strip covers 3-px CA removal + 3-px chroma denoise with zero strip seams
        final int HALO = 6;
        final int STRIP_H = Math.max(32, Math.min(128, (2 * 1024 * 1024) / Math.max(1, width)));
        final int max_buf_rows = STRIP_H + 2 * HALO;

        final int [] strip_in = new int[width * max_buf_rows];
        final int [] strip_ca = new int[width * max_buf_rows];
        final int [] strip_out = new int[width * STRIP_H];
        final byte [] y_buf = new byte[width * max_buf_rows];
        final byte [] cb_buf = new byte[width * max_buf_rows];
        final byte [] cr_buf = new byte[width * max_buf_rows];

        final int threads = Math.max(1, Math.min(16, num_threads));
        ExecutorService pool = (threads > 1) ? Executors.newFixedThreadPool(threads - 1) : null;
        try {
            // Preserve the last HALO unmodified rows of each strip so the next strip's top halo
            // reads original source pixels rather than already-overwritten rows from bitmap!
            final int [] prev_tail = new int[width * HALO];
            int prev_tail_start_y = -1;
            int prev_tail_count = 0;

            for(int y0 = 0; y0 < height; y0 += STRIP_H) {
                final int batch_h = Math.min(STRIP_H, height - y0);
                final int read_y0 = Math.max(0, y0 - HALO);
                final int read_y1 = Math.min(height, y0 + batch_h + HALO);
                final int buf_rows = read_y1 - read_y0;
                final int out_offset = y0 - read_y0; // local row index of y0 inside strip buffers

                // Populate strip_in: use unmodified prev_tail rows for top halo, read fresh rows from bitmap for the rest
                int fresh_y0 = read_y0;
                if( prev_tail_count > 0 && read_y0 >= prev_tail_start_y && read_y0 < prev_tail_start_y + prev_tail_count ) {
                    int copy_avail = (prev_tail_start_y + prev_tail_count) - read_y0;
                    int copy_rows = Math.min(copy_avail, out_offset);
                    if( copy_rows > 0 ) {
                        int src_off = (read_y0 - prev_tail_start_y) * width;
                        System.arraycopy(prev_tail, src_off, strip_in, 0, copy_rows * width);
                        fresh_y0 = read_y0 + copy_rows;
                    }
                }
                int fresh_rows = read_y1 - fresh_y0;
                if( fresh_rows > 0 ) {
                    bitmap.getPixels(strip_in, (fresh_y0 - read_y0) * width, width, 0, fresh_y0, width, fresh_rows);
                }

                // Save unmodified bottom halo rows of the current output batch before bitmap is overwritten
                int tail_y0 = Math.max(read_y0, y0 + batch_h - HALO);
                int tail_rows = (y0 + batch_h) - tail_y0;
                if( tail_rows > 0 ) {
                    System.arraycopy(strip_in, (tail_y0 - read_y0) * width, prev_tail, 0, tail_rows * width);
                    prev_tail_start_y = tail_y0;
                    prev_tail_count = tail_rows;
                }

                // Step 0: Repair any stray isolated dead-black pinhole specks before CA/denoising (parallel)
                final AtomicInteger next_pin = new AtomicInteger(0);
                runParallel(pool, Math.min(threads, buf_rows), () -> {
                    for(;;) {
                        int r0 = next_pin.getAndAdd(8);
                        if( r0 >= buf_rows ) break;
                        int r1 = Math.min(buf_rows, r0 + 8);
                        repairPinholeArtifactsStrip(strip_in, width, buf_rows, r0, r1);
                    }
                });

                // Step 1: Extract luminance Y for CA edge detection across all loaded rows (parallel)
                final AtomicInteger next_y1 = new AtomicInteger(0);
                runParallel(pool, Math.min(threads, buf_rows), () -> {
                    for(;;) {
                        int r0 = next_y1.getAndAdd(8);
                        if( r0 >= buf_rows ) break;
                        int r1 = Math.min(buf_rows, r0 + 8);
                        for(int r = r0; r < r1; r++) {
                            int off = r * width;
                            for(int x = 0; x < width; x++) {
                                int p = strip_in[off + x];
                                y_buf[off + x] = (byte) ((77 * ((p >>> 16) & 0xFF) + 150 * ((p >>> 8) & 0xFF) + 29 * (p & 0xFF) + 128) >> 8);
                            }
                        }
                    }
                });

                // Step 2: Edge-guided Chromatic Aberration removal across [out_offset - 3 .. out_offset + batch_h + 3]
                final int ca_y0 = Math.max(0, out_offset - 3);
                final int ca_y1 = Math.min(buf_rows, out_offset + batch_h + 3);
                final int ca_rows = ca_y1 - ca_y0;
                final AtomicInteger next_ca = new AtomicInteger(ca_y0);
                runParallel(pool, Math.min(threads, ca_rows), () -> {
                    for(;;) {
                        int r0 = next_ca.getAndAdd(8);
                        if( r0 >= ca_y1 ) break;
                        int r1 = Math.min(ca_y1, r0 + 8);
                        removeChromaticAberrationStrip(strip_in, strip_ca, y_buf, width, buf_rows, r0, r1);
                    }
                });

                // Step 3: Extract Y, Cb, Cr from CA-cleaned strip across [ca_y0 .. ca_y1] (parallel)
                final AtomicInteger next_ycc = new AtomicInteger(ca_y0);
                runParallel(pool, Math.min(threads, ca_rows), () -> {
                    for(;;) {
                        int r0 = next_ycc.getAndAdd(8);
                        if( r0 >= ca_y1 ) break;
                        int r1 = Math.min(ca_y1, r0 + 8);
                        for(int r = r0; r < r1; r++) {
                            int off = r * width;
                            for(int x = 0; x < width; x++) {
                                int p = strip_ca[off + x];
                                int rv = (p >>> 16) & 0xFF;
                                int gv = (p >>> 8) & 0xFF;
                                int bv = p & 0xFF;
                                y_buf[off + x] = (byte) ((77 * rv + 150 * gv + 29 * bv + 128) >> 8);
                                cb_buf[off + x] = (byte) ((-43 * rv - 85 * gv + 128 * bv) >> 8);
                                cr_buf[off + x] = (byte) ((128 * rv - 107 * gv - 21 * bv) >> 8);
                            }
                        }
                    }
                });

                // Step 4: Stronger edge-preserving YCbCr denoising across output batch [out_offset .. out_offset + batch_h]
                final int den_y1 = out_offset + batch_h;
                final AtomicInteger next_den = new AtomicInteger(out_offset);
                runParallel(pool, Math.min(threads, batch_h), () -> {
                    for(;;) {
                        int r0 = next_den.getAndAdd(8);
                        if( r0 >= den_y1 ) break;
                        int r1 = Math.min(den_y1, r0 + 8);
                        denoiseStripGentle(strip_ca, strip_out, y_buf, cb_buf, cr_buf, width, buf_rows, r0, r1, out_offset);
                    }
                });

                bitmap.setPixels(strip_out, 0, width, 0, y0, width, batch_h);
            }
        }
        finally {
            if( pool != null ) {
                pool.shutdownNow();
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
            Bitmap result = renderSuperPanorama(source, null, panorama_pics_per_screen, 0.0f, camera_angle_y, crop, grid_cols, grid_rows, 1.0f, false, true, null);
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
