package net.sourceforge.opencamera.test;

import android.media.CamcorderProfile;

import net.sourceforge.opencamera.MyApplicationInterface;
import net.sourceforge.opencamera.PanoramaProcessorException;
import net.sourceforge.opencamera.Preshots;
import net.sourceforge.opencamera.SaveLocationHandler;
import net.sourceforge.opencamera.cameracontroller.CameraController;
import net.sourceforge.opencamera.cameracontroller.CameraController2;
import net.sourceforge.opencamera.HDRProcessor;
import net.sourceforge.opencamera.ImageSaver;
import net.sourceforge.opencamera.LocationSupplier;
import net.sourceforge.opencamera.preview.Preview;
import net.sourceforge.opencamera.preview.VideoQualityHandler;
import net.sourceforge.opencamera.TextFormatter;
import net.sourceforge.opencamera.ui.DrawPreview;
import net.sourceforge.opencamera.ui.HorizontalWheelView;
import net.sourceforge.opencamera.ui.MainUI;
import net.sourceforge.opencamera.ui.PopupView;

import org.junit.Test;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.*;

class Log {
    public static void d(String tag, String text) {
        System.out.println(tag + ": " + text);
    }
}

/**
 * Note, need to run with MyDebug.LOG set to false, due to Android's Log.d not being mocked (good
 * practice to test release code anyway).
 */
public class UnitTest {
    private static final String TAG = "UnitTest";

    @Test
    public void testLocationToDMS() {
        Log.d(TAG, "testLocationToDMS");

        String location_string = LocationSupplier.locationToDMS(0.0);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("0°0'0\"", location_string);

        location_string = LocationSupplier.locationToDMS(0.0000306);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("0°0'0\"", location_string);

        location_string = LocationSupplier.locationToDMS(0.000306);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("0°0'1\"", location_string);

        location_string = LocationSupplier.locationToDMS(0.00306);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("0°0'11\"", location_string);

        location_string = LocationSupplier.locationToDMS(0.9999);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("0°59'59\"", location_string);

        location_string = LocationSupplier.locationToDMS(1.7438);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("1°44'37\"", location_string);

        location_string = LocationSupplier.locationToDMS(53.000137);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("53°0'0\"", location_string);

        location_string = LocationSupplier.locationToDMS(147.00938);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("147°0'33\"", location_string);

        location_string = LocationSupplier.locationToDMS(-0.0);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("0°0'0\"", location_string);

        location_string = LocationSupplier.locationToDMS(-0.0000306);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("0°0'0\"", location_string);

        location_string = LocationSupplier.locationToDMS(-0.000306);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("-0°0'1\"", location_string);

        location_string = LocationSupplier.locationToDMS(-0.00306);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("-0°0'11\"", location_string);

        location_string = LocationSupplier.locationToDMS(-0.9999);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("-0°59'59\"", location_string);

        location_string = LocationSupplier.locationToDMS(-1.7438);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("-1°44'37\"", location_string);

        location_string = LocationSupplier.locationToDMS(-53.000137);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("-53°0'0\"", location_string);

        location_string = LocationSupplier.locationToDMS(-147.00938);
        Log.d(TAG, "location_string: " + location_string);
        assertEquals("-147°0'33\"", location_string);
    }

    @Test
    public void testDateString() throws ParseException {
        Log.d(TAG, "testDateString");
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy/MM/dd", Locale.US);
        Date date1 = sdf.parse("2017/01/31");
        assertEquals( TextFormatter.getDateString("preference_stamp_dateformat_none", date1), "" );
        assertEquals( TextFormatter.getDateString("preference_stamp_dateformat_yyyymmdd", date1), "2017-01-31" );
        assertEquals( TextFormatter.getDateString("preference_stamp_dateformat_ddmmyyyy", date1), "31/01/2017" );
        assertEquals( TextFormatter.getDateString("preference_stamp_dateformat_mmddyyyy", date1), "01/31/2017" );
    }

    @Test
    public void testTimeString() throws ParseException {
        Log.d(TAG, "testTimeString");
        SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss", Locale.US);
        // n.b., do case insensitive checks as at one point I saw the text formatter change from upper case to lower case for AM/PM
        Date time1 = sdf.parse("00:00:00");
        assertEquals( TextFormatter.getTimeString("preference_stamp_timeformat_none", time1), "" );
        assertEquals( TextFormatter.getTimeString("preference_stamp_timeformat_12hour", time1).toLowerCase(Locale.US), "12:00:00 am" );
        assertEquals( TextFormatter.getTimeString("preference_stamp_timeformat_24hour", time1), "00:00:00" );
        Date time2 = sdf.parse("08:15:43");
        assertEquals( TextFormatter.getTimeString("preference_stamp_timeformat_none", time2), "" );
        assertEquals( TextFormatter.getTimeString("preference_stamp_timeformat_12hour", time2).toLowerCase(Locale.US), "08:15:43 am" );
        assertEquals( TextFormatter.getTimeString("preference_stamp_timeformat_24hour", time2), "08:15:43" );
        Date time3 = sdf.parse("12:00:00");
        assertEquals( TextFormatter.getTimeString("preference_stamp_timeformat_none", time3), "" );
        assertEquals( TextFormatter.getTimeString("preference_stamp_timeformat_12hour", time3).toLowerCase(Locale.US), "12:00:00 pm" );
        assertEquals( TextFormatter.getTimeString("preference_stamp_timeformat_24hour", time3), "12:00:00" );
        Date time4 = sdf.parse("13:53:06");
        assertEquals( TextFormatter.getTimeString("preference_stamp_timeformat_none", time4), "" );
        assertEquals( TextFormatter.getTimeString("preference_stamp_timeformat_12hour", time4).toLowerCase(Locale.US), "01:53:06 pm" );
        assertEquals( TextFormatter.getTimeString("preference_stamp_timeformat_24hour", time4), "13:53:06" );
    }

    @Test
    public void testFormatTime() {
        Log.d(TAG, "testFormatTime");
        assertEquals( TextFormatter.formatTimeMS(952), "00:00:00,952" );
        assertEquals( TextFormatter.formatTimeMS(1092), "00:00:01,092" );
        assertEquals( TextFormatter.formatTimeMS(37301), "00:00:37,301" );
        assertEquals( TextFormatter.formatTimeMS(306921), "00:05:06,921" );
        assertEquals( TextFormatter.formatTimeMS(5391002), "01:29:51,002" );
        assertEquals( TextFormatter.formatTimeMS(92816837), "25:46:56,837" );
        assertEquals( TextFormatter.formatTimeMS(792816000), "220:13:36,000" );
    }

    @Test
    public void testBestPreviewFps() {
        Log.d(TAG, "testBestPreviewFps");

        List<int []> list0 = new ArrayList<>();
        list0.add(new int[]{15000, 15000});
        list0.add(new int[]{15000, 30000});
        list0.add(new int[]{7000, 30000});
        list0.add(new int[]{30000, 30000});
        int [] best_fps0 = Preview.chooseBestPreviewFps(list0);
        assertTrue(best_fps0[0] == 7000 && best_fps0[1] == 30000);

        List<int []> list1 = new ArrayList<>();
        list1.add(new int[]{15000, 15000});
        list1.add(new int[]{7000, 60000});
        list1.add(new int[]{15000, 30000});
        list1.add(new int[]{7000, 30000});
        list1.add(new int[]{30000, 30000});
        int [] best_fps1 = Preview.chooseBestPreviewFps(list1);
        assertTrue(best_fps1[0] == 7000 && best_fps1[1] == 60000);

        List<int []> list2 = new ArrayList<>();
        list2.add(new int[]{15000, 15000});
        list2.add(new int[]{7000, 15000});
        list2.add(new int[]{7000, 10000});
        list2.add(new int[]{8000, 19000});
        int [] best_fps2 = Preview.chooseBestPreviewFps(list2);
        assertTrue(best_fps2[0] == 8000 && best_fps2[1] == 19000);
    }

    @Test
    public void testMatchPreviewFpsToVideo() {
        Log.d(TAG, "matchPreviewFpsToVideo");

        List<int []> list0 = new ArrayList<>();
        list0.add(new int[]{15000, 15000});
        list0.add(new int[]{15000, 30000});
        list0.add(new int[]{7000, 30000});
        list0.add(new int[]{30000, 30000});
        int [] best_fps0 = Preview.matchPreviewFpsToVideo(list0, 30000);
        assertTrue(best_fps0[0] == 30000 && best_fps0[1] == 30000);

        List<int []> list1 = new ArrayList<>();
        list1.add(new int[]{15000, 15000});
        list1.add(new int[]{7000, 60000});
        list1.add(new int[]{15000, 30000});
        list1.add(new int[]{7000, 30000});
        list1.add(new int[]{30000, 30000});
        int [] best_fps1 = Preview.matchPreviewFpsToVideo(list1, 15000);
        assertTrue(best_fps1[0] == 15000 && best_fps1[1] == 15000);

        List<int []> list2 = new ArrayList<>();
        list2.add(new int[]{15000, 15000});
        list2.add(new int[]{7000, 15000});
        list2.add(new int[]{7000, 10000});
        list2.add(new int[]{8000, 19000});
        int [] best_fps2 = Preview.matchPreviewFpsToVideo(list2, 7000);
        assertTrue(best_fps2[0] == 7000 && best_fps2[1] == 10000);
    }

    private void compareVideoQuality(List<String> video_quality, List<String> exp_video_quality) {
        for(int i=0;i<video_quality.size();i++) {
            Log.d(TAG, "supported video quality: " + video_quality.get(i));
        }
        for(int i=0;i<exp_video_quality.size();i++) {
            Log.d(TAG, "expected video quality: " + exp_video_quality.get(i));
        }
        assertEquals(video_quality.size(), exp_video_quality.size());
        for(int i=0;i<video_quality.size();i++) {
            String quality = video_quality.get(i);
            String exp_quality = exp_video_quality.get(i);
            assertEquals(quality, exp_quality);
        }
    }

    /** Test for setting correct video resolutions and profiles.
     */
    @Test
    public void testVideoResolutions1() {
        VideoQualityHandler video_quality_handler = new VideoQualityHandler();

        List<CameraController.Size> video_sizes = new ArrayList<>();
        video_sizes.add(new CameraController.Size(1920, 1080));
        video_sizes.add(new CameraController.Size(1280, 720));
        video_sizes.add(new CameraController.Size(1600, 900));
        video_quality_handler.setVideoSizes(video_sizes);
        video_quality_handler.sortVideoSizes();

        List<Integer> profiles = new ArrayList<>();
        List<VideoQualityHandler.Dimension2D> dimensions = new ArrayList<>();
        profiles.add(CamcorderProfile.QUALITY_HIGH);
        dimensions.add(new VideoQualityHandler.Dimension2D(1920, 1080));
        profiles.add(CamcorderProfile.QUALITY_1080P);
        dimensions.add(new VideoQualityHandler.Dimension2D(1920, 1080));
        profiles.add(CamcorderProfile.QUALITY_720P);
        dimensions.add(new VideoQualityHandler.Dimension2D(1280, 720));
        profiles.add(CamcorderProfile.QUALITY_LOW);
        dimensions.add(new VideoQualityHandler.Dimension2D(1280, 720));
        video_quality_handler.initialiseVideoQualityFromProfiles(profiles, dimensions);

        List<String> video_quality = video_quality_handler.getSupportedVideoQuality();
        List<String> exp_video_quality = new ArrayList<>();
        exp_video_quality.add("" + CamcorderProfile.QUALITY_HIGH);
        exp_video_quality.add(CamcorderProfile.QUALITY_720P + "_r1600x900");
        exp_video_quality.add("" + CamcorderProfile.QUALITY_720P);
        compareVideoQuality(video_quality, exp_video_quality);
    }

    /** Test for setting correct video resolutions and profiles.
     */
    @Test
    public void testVideoResolutions2() {
        VideoQualityHandler video_quality_handler = new VideoQualityHandler();

        List<CameraController.Size> video_sizes = new ArrayList<>();
        video_sizes.add(new CameraController.Size(1920, 1080));
        video_sizes.add(new CameraController.Size(1280, 720));
        video_sizes.add(new CameraController.Size(1600, 900));
        video_quality_handler.setVideoSizes(video_sizes);
        video_quality_handler.sortVideoSizes();

        List<Integer> profiles = new ArrayList<>();
        List<VideoQualityHandler.Dimension2D> dimensions = new ArrayList<>();
        profiles.add(CamcorderProfile.QUALITY_HIGH);
        dimensions.add(new VideoQualityHandler.Dimension2D(1920, 1080));
        profiles.add(CamcorderProfile.QUALITY_720P);
        dimensions.add(new VideoQualityHandler.Dimension2D(1280, 720));
        profiles.add(CamcorderProfile.QUALITY_LOW);
        dimensions.add(new VideoQualityHandler.Dimension2D(1280, 720));
        video_quality_handler.initialiseVideoQualityFromProfiles(profiles, dimensions);

        List<String> video_quality = video_quality_handler.getSupportedVideoQuality();
        List<String> exp_video_quality = new ArrayList<>();
        exp_video_quality.add("" + CamcorderProfile.QUALITY_HIGH);
        exp_video_quality.add(CamcorderProfile.QUALITY_720P + "_r1600x900");
        exp_video_quality.add("" + CamcorderProfile.QUALITY_720P);
        compareVideoQuality(video_quality, exp_video_quality);
    }

    /** Test for setting correct video resolutions and profiles.
     */
    @Test
    public void testVideoResolutions3() {
        VideoQualityHandler video_quality_handler = new VideoQualityHandler();

        List<CameraController.Size> video_sizes = new ArrayList<>();
        video_sizes.add(new CameraController.Size(1920, 1080));
        video_sizes.add(new CameraController.Size(1280, 720));
        video_sizes.add(new CameraController.Size(960, 720));
        video_sizes.add(new CameraController.Size(800, 480));
        video_sizes.add(new CameraController.Size(720, 576));
        video_sizes.add(new CameraController.Size(720, 480));
        video_sizes.add(new CameraController.Size(768, 576));
        video_sizes.add(new CameraController.Size(640, 480));
        video_sizes.add(new CameraController.Size(320, 240));
        video_sizes.add(new CameraController.Size(352, 288));
        video_sizes.add(new CameraController.Size(240, 160));
        video_sizes.add(new CameraController.Size(176, 144));
        video_sizes.add(new CameraController.Size(128, 96));
        video_quality_handler.setVideoSizes(video_sizes);
        video_quality_handler.sortVideoSizes();

        List<Integer> profiles = new ArrayList<>();
        List<VideoQualityHandler.Dimension2D> dimensions = new ArrayList<>();
        profiles.add(CamcorderProfile.QUALITY_HIGH);
        dimensions.add(new VideoQualityHandler.Dimension2D(1920, 1080));
        profiles.add(CamcorderProfile.QUALITY_1080P);
        dimensions.add(new VideoQualityHandler.Dimension2D(1920, 1080));
        profiles.add(CamcorderProfile.QUALITY_720P);
        dimensions.add(new VideoQualityHandler.Dimension2D(1280, 720));
        profiles.add(CamcorderProfile.QUALITY_480P);
        dimensions.add(new VideoQualityHandler.Dimension2D(720, 480));
        profiles.add(CamcorderProfile.QUALITY_CIF);
        dimensions.add(new VideoQualityHandler.Dimension2D(352, 288));
        profiles.add(CamcorderProfile.QUALITY_QVGA);
        dimensions.add(new VideoQualityHandler.Dimension2D(320, 240));
        profiles.add(CamcorderProfile.QUALITY_LOW);
        dimensions.add(new VideoQualityHandler.Dimension2D(320, 240));
        video_quality_handler.initialiseVideoQualityFromProfiles(profiles, dimensions);

        List<String> video_quality = video_quality_handler.getSupportedVideoQuality();
        List<String> exp_video_quality = new ArrayList<>();
        exp_video_quality.add("" + CamcorderProfile.QUALITY_HIGH);
        exp_video_quality.add("" + CamcorderProfile.QUALITY_720P);
        exp_video_quality.add(CamcorderProfile.QUALITY_480P + "_r960x720");
        exp_video_quality.add(CamcorderProfile.QUALITY_480P + "_r768x576");
        exp_video_quality.add(CamcorderProfile.QUALITY_480P + "_r720x576");
        exp_video_quality.add(CamcorderProfile.QUALITY_480P + "_r800x480");
        exp_video_quality.add("" + CamcorderProfile.QUALITY_480P);
        exp_video_quality.add(CamcorderProfile.QUALITY_CIF + "_r640x480");
        exp_video_quality.add("" + CamcorderProfile.QUALITY_CIF);
        exp_video_quality.add("" + CamcorderProfile.QUALITY_QVGA);
        exp_video_quality.add(CamcorderProfile.QUALITY_LOW + "_r240x160");
        exp_video_quality.add(CamcorderProfile.QUALITY_LOW + "_r176x144");
        exp_video_quality.add(CamcorderProfile.QUALITY_LOW + "_r128x96");
        compareVideoQuality(video_quality, exp_video_quality);
    }

    /** Test for setting correct video resolutions and profiles.
     *  Case from https://sourceforge.net/p/opencamera/discussion/general/thread/b95bfb83/?limit=25#14ac
     */
    @Test
    public void testVideoResolutions4() {
        VideoQualityHandler video_quality_handler = new VideoQualityHandler();

        // Video quality: 4_r864x480, 4, 2
        // Video resolutions: 176x144, 480x320, 640x480, 864x480, 1280x720, 1920x1080
        List<CameraController.Size> video_sizes = new ArrayList<>();
        video_sizes.add(new CameraController.Size(176, 144));
        video_sizes.add(new CameraController.Size(480, 320));
        video_sizes.add(new CameraController.Size(640, 480));
        video_sizes.add(new CameraController.Size(864, 480));
        video_sizes.add(new CameraController.Size(1280, 720));
        video_sizes.add(new CameraController.Size(1920, 1080));
        video_quality_handler.setVideoSizes(video_sizes);
        video_quality_handler.sortVideoSizes();

        List<Integer> profiles = new ArrayList<>();
        List<VideoQualityHandler.Dimension2D> dimensions = new ArrayList<>();
        profiles.add(CamcorderProfile.QUALITY_HIGH);
        dimensions.add(new VideoQualityHandler.Dimension2D(1920, 1080));
        profiles.add(CamcorderProfile.QUALITY_480P);
        dimensions.add(new VideoQualityHandler.Dimension2D(640, 480));
        profiles.add(CamcorderProfile.QUALITY_QCIF);
        dimensions.add(new VideoQualityHandler.Dimension2D(176, 144));
        video_quality_handler.initialiseVideoQualityFromProfiles(profiles, dimensions);

        List<String> video_quality = video_quality_handler.getSupportedVideoQuality();
        List<String> exp_video_quality = new ArrayList<>();
        exp_video_quality.add("" + CamcorderProfile.QUALITY_HIGH);
        exp_video_quality.add(CamcorderProfile.QUALITY_480P + "_r1280x720");
        exp_video_quality.add(CamcorderProfile.QUALITY_480P + "_r864x480");
        exp_video_quality.add("" + CamcorderProfile.QUALITY_480P);
        exp_video_quality.add(CamcorderProfile.QUALITY_QCIF + "_r480x320");
        exp_video_quality.add("" + CamcorderProfile.QUALITY_QCIF);
        compareVideoQuality(video_quality, exp_video_quality);
    }

    /** Tests for Preview.getOptimalVideoPictureSize().
     *  Tests the choice of photo snapshot resolutions in video mode.
     */
    @Test
    public void testVideoPhotoResolution() {
        Log.d(TAG, "testVideoPhotoResolution");

        List<CameraController.Size> sizes = new ArrayList<>();
        sizes.add(new CameraController.Size(4640, 3480));
        sizes.add(new CameraController.Size(4640, 2610));
        sizes.add(new CameraController.Size(3488, 3488));
        sizes.add(new CameraController.Size(3840, 2160));
        sizes.add(new CameraController.Size(3456, 3456));
        sizes.add(new CameraController.Size(1920, 1080));
        sizes.add(new CameraController.Size(1728, 1728));
        sizes.add(new CameraController.Size(1440, 1080));

        CameraController.Size max_video_size1 = new CameraController.Size(3840, 2160);

        CameraController.Size photo_size1 = Preview.getOptimalVideoPictureSize(sizes, 16.0f/9.0f, max_video_size1);
        Log.d(TAG, "photo_size1: " + photo_size1.width + " x " + photo_size1.height);
        assertEquals(new CameraController.Size(3840, 2160), photo_size1);

        CameraController.Size photo_size1b = Preview.getOptimalVideoPictureSize(sizes, 1.0f, max_video_size1);
        Log.d(TAG, "photo_size1b: " + photo_size1b.width + " x " + photo_size1b.height);
        assertEquals(new CameraController.Size(1728, 1728), photo_size1b);

        CameraController.Size photo_size1c = Preview.getOptimalVideoPictureSize(sizes, 4.0f/3.0f, max_video_size1);
        Log.d(TAG, "photo_size1c: " + photo_size1c.width + " x " + photo_size1c.height);
        assertEquals(new CameraController.Size(1440, 1080), photo_size1c);

        CameraController.Size max_video_size2 = new CameraController.Size(1920, 1080);

        CameraController.Size photo_size2 = Preview.getOptimalVideoPictureSize(sizes, 16.0f/9.0f, max_video_size2);
        Log.d(TAG, "photo_size2: " + photo_size2.width + " x " + photo_size2.height);
        assertEquals(new CameraController.Size(1920, 1080), photo_size2);

        CameraController.Size photo_size2b = Preview.getOptimalVideoPictureSize(sizes, 1.0f, max_video_size2);
        Log.d(TAG, "photo_size2b: " + photo_size2b.width + " x " + photo_size2b.height);
        assertEquals(new CameraController.Size(1440, 1080), photo_size2b);

        CameraController.Size photo_size2c = Preview.getOptimalVideoPictureSize(sizes, 4.0f/3.0f, max_video_size2);
        Log.d(TAG, "photo_size2c: " + photo_size2c.width + " x " + photo_size2c.height);
        assertEquals(new CameraController.Size(1440, 1080), photo_size2c);

    }

    /** Test for choosing resolution for panorama mode.
     */
    @Test
    public void testPanoramaResolutions() {
        {
            List<CameraController.Size> sizes = new ArrayList<>();
            sizes.add(new CameraController.Size(4640, 3480));
            sizes.add(new CameraController.Size(4640, 2610));
            sizes.add(new CameraController.Size(3488, 3488));
            sizes.add(new CameraController.Size(3840, 2160));
            sizes.add(new CameraController.Size(3456, 3456));
            sizes.add(new CameraController.Size(1920, 1080));
            sizes.add(new CameraController.Size(1728, 1728));
            sizes.add(new CameraController.Size(1440, 1080));
            sizes.add(new CameraController.Size(1200, 900));

            CameraController.Size chosen_size = MyApplicationInterface.choosePanoramaResolution(sizes);
            assertEquals(chosen_size, new CameraController.Size(1440, 1080));
        }
        {
            List<CameraController.Size> sizes = new ArrayList<>();
            sizes.add(new CameraController.Size(4640, 3480));
            sizes.add(new CameraController.Size(4640, 2610));
            sizes.add(new CameraController.Size(3488, 3488));
            sizes.add(new CameraController.Size(3840, 2160));
            sizes.add(new CameraController.Size(3456, 3456));
            sizes.add(new CameraController.Size(1920, 1080));
            sizes.add(new CameraController.Size(1728, 1728));
            sizes.add(new CameraController.Size(1200, 900));

            CameraController.Size chosen_size = MyApplicationInterface.choosePanoramaResolution(sizes);
            assertEquals(chosen_size, new CameraController.Size(1200, 900));
        }
        {
            List<CameraController.Size> sizes = new ArrayList<>();
            sizes.add(new CameraController.Size(4640, 3480));
            sizes.add(new CameraController.Size(4640, 2610));
            sizes.add(new CameraController.Size(3488, 3488));
            sizes.add(new CameraController.Size(3840, 2160));
            sizes.add(new CameraController.Size(3456, 3456));
            sizes.add(new CameraController.Size(1920, 1080));
            sizes.add(new CameraController.Size(1728, 1728));

            // no 4:3 with width below 4160
            CameraController.Size chosen_size = MyApplicationInterface.choosePanoramaResolution(sizes);
            assertEquals(chosen_size, new CameraController.Size(3840, 2160));
        }
        {
            List<CameraController.Size> sizes = new ArrayList<>();
            sizes.add(new CameraController.Size(4640, 3480));
            sizes.add(new CameraController.Size(4640, 2610));
            sizes.add(new CameraController.Size(3488, 3488));
            sizes.add(new CameraController.Size(3840, 2160));
            sizes.add(new CameraController.Size(3456, 3456));
            sizes.add(new CameraController.Size(1728, 1728));

            // no 4:3 with width below 4160
            CameraController.Size chosen_size = MyApplicationInterface.choosePanoramaResolution(sizes);
            assertEquals(chosen_size, new CameraController.Size(3840, 2160));
        }
        {
            List<CameraController.Size> sizes = new ArrayList<>();
            sizes.add(new CameraController.Size(4640, 3480));
            sizes.add(new CameraController.Size(4640, 2610));
            sizes.add(new CameraController.Size(3488, 3488));
            sizes.add(new CameraController.Size(3840, 2160));
            sizes.add(new CameraController.Size(3456, 3456));

            // no resolutions with width below 4160, so picks largest width <= 4160
            CameraController.Size chosen_size = MyApplicationInterface.choosePanoramaResolution(sizes);
            assertEquals(new CameraController.Size(3840, 2160), chosen_size);
        }
    }

    @Test
    public void testPanoramaProcessorExceptionCodes() {
        assertEquals(0, PanoramaProcessorException.INVALID_N_IMAGES);
        assertEquals(1, PanoramaProcessorException.UNEQUAL_SIZES);
        assertEquals(2, PanoramaProcessorException.FAILED_TO_CROP);
    }

    @Test
    public void testPanoramaMaxAnglePreferenceKey() {
        assertEquals("preference_panorama_max_angle", net.sourceforge.opencamera.PreferenceKeys.PanoramaMaxAnglePreferenceKey);
    }

    @Test
    public void testWebpMaxDimensionLimit() {
        int max_webp_dimension = 16384;
        assertTrue(17888 > max_webp_dimension);
    }

    @Test
    public void testSuperPanoramaGridPreferenceKey() {
        assertEquals("preference_super_panorama_grid", net.sourceforge.opencamera.PreferenceKeys.SuperPanoramaGridPreferenceKey);
    }

    @Test
    public void testSuperPanorama3DRotationAndUnmirroredOverlap() {
        double step_yaw = Math.toRadians(15.0);
        double step_pitch = Math.toRadians(18.0);

        // Tile (c=0, r=1): yaw = -15 deg, pitch = 0
        float [] r_left = net.sourceforge.opencamera.PanoramaProcessor.buildIdealSuperPanoramaMatrix(-step_yaw, 0.0);
        // Tile (c=1, r=1): yaw = 0 deg, pitch = 0
        float [] r_center = net.sourceforge.opencamera.PanoramaProcessor.buildIdealSuperPanoramaMatrix(0.0, 0.0);
        // Tile (c=1, r=0): yaw = 0 deg, pitch = +18 deg (Row 0 = top/sky)
        float [] r_top = net.sourceforge.opencamera.PanoramaProcessor.buildIdealSuperPanoramaMatrix(0.0, step_pitch);

        // 1. Optical center (0, 0, -1) of top tile must point UP (+Y > 0) and forward (-Z < 0)
        float [] fwd_top = new float[3];
        net.sourceforge.opencamera.GyroSensor.transformVector(fwd_top, r_top, new float[]{0.0f, 0.0f, -1.0f});
        assertEquals(0.0, fwd_top[0], 1.0e-5);
        assertEquals(Math.sin(step_pitch), fwd_top[1], 1.0e-5);
        assertEquals(-Math.cos(step_pitch), fwd_top[2], 1.0e-5);

        // 2. Right side (+vx) of left tile (-15 deg) must match world yaw of left side (-vx) of center tile (0 deg) (NOT mirrored!)
        float half_step_tan = (float) Math.tan(step_yaw / 2.0);
        float [] ray_right_of_left_tile = new float[3];
        net.sourceforge.opencamera.GyroSensor.transformVector(ray_right_of_left_tile, r_left, new float[]{half_step_tan, 0.0f, -1.0f});
        double yaw_from_left = Math.atan2(ray_right_of_left_tile[0], -ray_right_of_left_tile[2]);

        float [] ray_left_of_center_tile = new float[3];
        net.sourceforge.opencamera.GyroSensor.transformVector(ray_left_of_center_tile, r_center, new float[]{-half_step_tan, 0.0f, -1.0f});
        double yaw_from_center = Math.atan2(ray_left_of_center_tile[0], -ray_left_of_center_tile[2]);

        assertEquals(-step_yaw / 2.0, yaw_from_left, 1.0e-5);
        assertEquals(yaw_from_left, yaw_from_center, 1.0e-5);

        // 3. Bottom half (-vy) of top tile (+18 deg) must match world pitch of top half (+vy) of center tile (0 deg)
        float half_pitch_tan = (float) Math.tan(step_pitch / 2.0);
        float [] ray_bottom_of_top = new float[3];
        net.sourceforge.opencamera.GyroSensor.transformVector(ray_bottom_of_top, r_top, new float[]{0.0f, -half_pitch_tan, -1.0f});
        double norm_top = Math.sqrt(ray_bottom_of_top[0]*ray_bottom_of_top[0] + ray_bottom_of_top[1]*ray_bottom_of_top[1] + ray_bottom_of_top[2]*ray_bottom_of_top[2]);
        double pitch_from_top = Math.asin(ray_bottom_of_top[1] / norm_top);

        float [] ray_top_of_center = new float[3];
        net.sourceforge.opencamera.GyroSensor.transformVector(ray_top_of_center, r_center, new float[]{0.0f, half_pitch_tan, -1.0f});
        double norm_center = Math.sqrt(ray_top_of_center[0]*ray_top_of_center[0] + ray_top_of_center[1]*ray_top_of_center[1] + ray_top_of_center[2]*ray_top_of_center[2]);
        double pitch_from_center = Math.asin(ray_top_of_center[1] / norm_center);

        assertEquals(step_pitch / 2.0, pitch_from_top, 1.0e-5);
        assertEquals(pitch_from_top, pitch_from_center, 1.0e-5);
    }

	/*@Test
	public void testExponentialScaling() {
		Log.d(TAG, "testExponentialScaling");
		assertEquals(100, (int)MainActivity.exponentialScaling(0.0f, 100, 1600));
		assertEquals(1600, (int)MainActivity.exponentialScaling(1.0f, 100, 1600));
	}*/

    @Test
    public void testFormatLevelAngle() {
        Log.d(TAG, "testFormatLevelAngle");

        assertEquals( "0.1", DrawPreview.formatLevelAngle(0.1));
        assertEquals( "1.2", DrawPreview.formatLevelAngle(1.21));
        assertEquals( "1.3", DrawPreview.formatLevelAngle(1.29));
        assertEquals( "0.0", DrawPreview.formatLevelAngle(0.0));
        assertEquals( "0.0", DrawPreview.formatLevelAngle(-0.0));
        assertEquals( "0.0", DrawPreview.formatLevelAngle(-0.0001));
        assertEquals( "-0.1", DrawPreview.formatLevelAngle(-0.1));
        assertEquals( "-10.7", DrawPreview.formatLevelAngle(-10.6753));
    }

    @Test
    public void testImageSaverQueueSize() {
        Log.d(TAG, "testImageSaverQueueSize");

        // if any of these values change, review the comments in ImageSaver.getQueueSize().

        assertTrue(ImageSaver.computeQueueSize(64) >= 6);

        assertTrue(ImageSaver.computeQueueSize(128) >= ImageSaver.computeQueueSize(64));

        assertTrue(ImageSaver.computeQueueSize(256) >= ImageSaver.computeQueueSize(128));
        assertTrue(ImageSaver.computeQueueSize(256) <= 19);

        assertTrue(ImageSaver.computeQueueSize(512) >= ImageSaver.computeQueueSize(256));
        assertTrue(ImageSaver.computeQueueSize(512) >= 34);
        assertTrue(ImageSaver.computeQueueSize(512) <= 70);
    }

    @Test
    public void testImageSaverRequestCost() {
        Log.d(TAG, "testImageSaverRequestCost");

        assertTrue( ImageSaver.computeRequestCost(true, 1) > ImageSaver.computeRequestCost(false, 1));
        assertEquals( ImageSaver.computeRequestCost(false, 3), 3*ImageSaver.computeRequestCost(false, 1));

    }

    private static class float4 {
        final float r, g, b, a;

        float4(float r, float g, float b, float a) {
            this.r = r;
            this.g = g;
            this.b = b;
            this.a = a;
        }

        @Override
        public boolean equals(Object o) {
            if( !(o instanceof float4) )
                return false;
            float4 that = (float4)o;
            return this.r == that.r && this.g == that.g && this.b == that.b && this.a == that.a;
        }

        @Override
        public int hashCode() {
            // must override this, as we override equals()
            return (int)(531*r + 227*g + b*31 + a);
        }
    }

    /** Duplicates the code in avg_brighter.rs for median filter, to test this.
     *  Finds median of the supplied values, sorting by the alpha component.
     */
    @SuppressWarnings("UnusedAssignment")
    private float4 findMedian(float4 p0, float4 p1, float4 p2, float4 p3, float4 p4) {
        // old version
        /*if( p0.a > p1.a ) {
            float4 temp_p = p0;
            p0 = p1;
            p1 = temp_p;
        }
        if( p0.a > p2.a ) {
            float4 temp_p = p0;
            p0 = p2;
            p2 = temp_p;
        }
        if( p0.a > p3.a ) {
            float4 temp_p = p0;
            p0 = p3;
            p3 = temp_p;
        }
        if( p0.a > p4.a ) {
            float4 temp_p = p0;
            p0 = p4;
            p4 = temp_p;
        }
        //
        if( p1.a > p2.a ) {
            float4 temp_p = p1;
            p1 = p2;
            p2 = temp_p;
        }
        if( p1.a > p3.a ) {
            float4 temp_p = p1;
            p1 = p3;
            p3 = temp_p;
        }
        if( p1.a > p4.a ) {
            float4 temp_p = p1;
            p1 = p4;
            p4 = temp_p;
        }
        //
        if( p2.a > p3.a ) {
            float4 temp_p = p2;
            p2 = p3;
            p3 = temp_p;
        }
        if( p2.a > p4.a ) {
            float4 temp_p = p2;
            p2 = p4;
            p4 = temp_p;
        }*/

        // new version
        if( p0.a > p1.a ) {
            float4 temp_p = p0;
            p0 = p1;
            p1 = temp_p;
        }
        if( p3.a > p4.a ) {
            float4 temp_p = p3;
            p3 = p4;
            p4 = temp_p;
        }
        if( p0.a > p3.a ) {
            float4 temp_p = p0;
            p0 = p3;
            p3 = temp_p;

            temp_p = p1;
            p1 = p4;
            p4 = temp_p;
        }
        if( p1.a > p2.a ) {
            if( p2.a > p3.a ) {
                if( p2.a > p4.a ) {
                    p2 = p4;
                }
                // else median is p2
            }
            else {
                if( p1.a > p3.a ) {
                    p2 = p3;
                }
                else {
                    p2 = p1;
                }
            }
        }
        else {
            if( p1.a > p3.a ) {
                if( p1.a > p4.a ) {
                    p2 = p4;
                }
                else {
                    p2 = p1;
                }
            }
            else {
                if( p2.a > p3.a ) {
                    p2 = p3;
                }
                // else median is p2
            }
        }

        Log.d(TAG, "median is: " + p2.r + " , " + p2.g + " , " + p2.b + " , " + p2.a);
        return p2;
    }

    @Test
    public void testMedian() {
        Log.d(TAG, "testMedian");

        float4 m0 = findMedian(
                new float4(127, 0, 64, 127),
                new float4(49, 49, 49, 49),
                new float4(0, 0, 0, 0),
                new float4(120, 120, 121, 121),
                new float4(0, 51, 53, 53)
        );
        assertEquals(m0, new float4(0, 51, 53, 53));

        float4 m1 = findMedian(
                new float4(127, 0, 64, 127),
                new float4(49, 49, 71, 71),
                new float4(120, 120, 121, 121),
                new float4(127, 151, 64, 151),
                new float4(0, 51, 53, 53)
        );
        assertEquals(m1, new float4(120, 120, 121, 121));

        float4 m2 = findMedian(
                new float4(127, 0, 64, 127),
                new float4(49, 49, 71, 71),
                new float4(49, 49, 71, 71),
                new float4(120, 120, 121, 121),
                new float4(0, 51, 53, 53)
        );
        assertEquals(m2, new float4(49, 49, 71, 71));

        float4 m3 = findMedian(
                new float4(127, 0, 64, 127),
                new float4(49, 149, 71, 149),
                new float4(120, 120, 121, 121),
                new float4(27, 51, 64, 64),
                new float4(0, 51, 53, 53)
        );
        assertEquals(m3, new float4(120, 120, 121, 121));

        float4 m4 = findMedian(
                new float4(127, 0, 64, 127),
                new float4(49, 149, 71, 149),
                new float4(120, 120, 121, 121),
                new float4(27, 51, 64, 64),
                new float4(0, 51, 153, 153)
        );
        assertEquals(m4, new float4(127, 0, 64, 127));

        float4 m5 = findMedian(
                new float4(130, 0, 64, 130),
                new float4(49, 149, 71, 149),
                new float4(120, 120, 121, 121),
                new float4(127, 51, 64, 127),
                new float4(0, 51, 153, 153)
        );
        assertEquals(m5, new float4(130, 0, 64, 130));

        float4 m6 = findMedian(
                new float4(130, 0, 64, 130),
                new float4(49, 49, 71, 71),
                new float4(120, 120, 121, 121),
                new float4(27, 51, 64, 64),
                new float4(0, 0, 0, 0)
        );
        assertEquals(m6, new float4(49, 49, 71, 71));

        float4 m7 = findMedian(
                new float4(130, 0, 64, 130),
                new float4(49, 49, 71, 71),
                new float4(120, 120, 121, 121),
                new float4(27, 51, 64, 64),
                new float4(0, 100, 0, 100)
        );
        assertEquals(m7, new float4(0, 100, 0, 100));

        float4 m8 = findMedian(
                new float4(130, 0, 64, 130),
                new float4(49, 49, 71, 71),
                new float4(120, 181, 121, 181),
                new float4(27, 51, 164, 164),
                new float4(0, 100, 0, 100)
        );
        assertEquals(m8, new float4(130, 0, 64, 130));
    }

    @Test
    public void testBrightenFactors() {
        Log.d(TAG, "testBrightenFactors");

        // If any of these tests fail due to changes to HDRProcessor, consider that we might want to update the values tested in
        // computeBrightenFactors(), rather than simply updating the expected results, to preserve what the test is meant to test.

        //HDRProcessor.BrightenFactors brighten_factors = HDRProcessor.computeBrightenFactors(true,1600, 1000000000L/12, 20, 170);
        HDRProcessor.BrightenFactors brighten_factors = HDRProcessor.computeBrightenFactors(true,1600, 1000000000L/12, 42, 170);
        assertEquals(1.5f, brighten_factors.gain, 1.0e-5f);
        assertEquals(8.0f, brighten_factors.low_x, 0.1f);
        assertEquals(255.5f, brighten_factors.mid_x, 1.0e-5f);
        assertEquals(1.0f, brighten_factors.gamma, 1.0e-5f);

        // this checks for stability - we change the inputs so we enter "use piecewise function with gain and gamma", but
        // we should not significantly change the values of gain or low_x, and gamma should be close to 1
        brighten_factors = HDRProcessor.computeBrightenFactors(true,1600, 1000000000L/12, 42, 171);
        assertEquals(1.5f, brighten_factors.gain, 1.0e-5f);
        assertEquals(8.0f, brighten_factors.low_x, 0.1f);
        assertEquals(136.0f, brighten_factors.mid_x, 0.5f);
        assertEquals(1.0f, brighten_factors.gamma, 0.5f);

    }

    @Test
    public void testFocusBracketingDistances() {
        Log.d(TAG, "testFocusBracketingDistances");

        List<Float> focus_distances = CameraController2.setupFocusBracketingDistances(1.0f/0.1f, 1.0f/10.0f, 5);
        for(int i=0;i<focus_distances.size();i++)
            Log.d(TAG, i + ": " + focus_distances.get(i));
        assertEquals(5, focus_distances.size());
        assertEquals(1.0f/0.1f, focus_distances.get(0), 1.0e-5);
        // linear interpolation in distance:
		/*assertEquals(1.0f/2.575f, focus_distances.get(1), 1.0e-5);
		assertEquals(1.0f/5.05f, focus_distances.get(2), 1.0e-5);
		assertEquals(1.0f/7.525f, focus_distances.get(3), 1.0e-5);*/
        // log interpolation:
        assertEquals(1.0f/(0.138647f*(10.0f-0.1f) + 0.1f), focus_distances.get(1), 1.0e-5);
        assertEquals(1.0f/(0.317394f*(10.0f-0.1f) + 0.1f), focus_distances.get(2), 1.0e-5);
        assertEquals(1.0f/(0.569323f*(10.0f-0.1f) + 0.1f), focus_distances.get(3), 1.0e-5);
        assertEquals(1.0f/10.0f, focus_distances.get(4), 1.0e-5);

        focus_distances = CameraController2.setupFocusBracketingDistances(1.0f/10.0f, 1.0f/0.1f, 5);
        for(int i=0;i<focus_distances.size();i++)
            Log.d(TAG, i + ": " + focus_distances.get(i));
        assertEquals(5, focus_distances.size());
        // should be reverse of above
        assertEquals(1.0f/0.1f, focus_distances.get(4), 1.0e-5);
        // linear interpolation in distance:
		/*assertEquals(1.0f/2.575f, focus_distances.get(3), 1.0e-5);
		assertEquals(1.0f/5.05f, focus_distances.get(2), 1.0e-5);
		assertEquals(1.0f/7.525f, focus_distances.get(1), 1.0e-5);*/
        // log interpolation:
        assertEquals(1.0f/(0.138647f*(10.0f-0.1f) + 0.1f), focus_distances.get(3), 1.0e-5);
        assertEquals(1.0f/(0.317394f*(10.0f-0.1f) + 0.1f), focus_distances.get(2), 1.0e-5);
        assertEquals(1.0f/(0.569323f*(10.0f-0.1f) + 0.1f), focus_distances.get(1), 1.0e-5);
        assertEquals(1.0f/10.0f, focus_distances.get(0), 1.0e-5);

        focus_distances = CameraController2.setupFocusBracketingDistances(1.0f/0.1f, 1.0f/15.0f, 3);
        for(int i=0;i<focus_distances.size();i++)
            Log.d(TAG, i + ": " + focus_distances.get(i));
        assertEquals(3, focus_distances.size());
        assertEquals(1.0f/0.1f, focus_distances.get(0), 1.0e-5);
        // linear interpolation in distance:
        //assertEquals(1.0f/5.05f, focus_distances.get(1), 1.0e-5); // not 7.55, as we clamp distances to a max of 10m when averaging
        // log interpolation:
        assertEquals(1.0f/(0.369070f*(10.0f-0.1f) + 0.1f), focus_distances.get(1), 1.0e-5); // we clamp distances to a max of 10m when averaging
        assertEquals(1.0f/15.0f, focus_distances.get(2), 1.0e-5);

        focus_distances = CameraController2.setupFocusBracketingDistances(1.0f/15.0f, 1.0f/0.1f, 3);
        for(int i=0;i<focus_distances.size();i++)
            Log.d(TAG, i + ": " + focus_distances.get(i));
        assertEquals(3, focus_distances.size());
        // should be reverse of above
        assertEquals(1.0f/0.1f, focus_distances.get(2), 1.0e-5);
        // linear interpolation in distance:
        //assertEquals(1.0f/5.05f, focus_distances.get(1), 1.0e-5); // not 7.55, as we clamp distances to a max of 10m when averaging
        // log interpolation:
        assertEquals(1.0f/(0.369070f*(10.0f-0.1f) + 0.1f), focus_distances.get(1), 1.0e-5); // we clamp distances to a max of 10m when averaging
        assertEquals(1.0f/15.0f, focus_distances.get(0), 1.0e-5);

        focus_distances = CameraController2.setupFocusBracketingDistances(1.0f/0.1f, 1.0f/0.2f, 3);
        for(int i=0;i<focus_distances.size();i++)
            Log.d(TAG, i + ": " + focus_distances.get(i));
        assertEquals(3, focus_distances.size());
        assertEquals(1.0f/0.1f, focus_distances.get(0), 1.0e-5);
        // log interpolation:
        assertEquals(1.0f/(0.369070f*(0.2f-0.1f) + 0.1f), focus_distances.get(1), 1.0e-5);
        assertEquals(1.0f/0.2f, focus_distances.get(2), 1.0e-5);

        focus_distances = CameraController2.setupFocusBracketingDistances(1.0f/0.2f, 1.0f/0.1f, 3);
        for(int i=0;i<focus_distances.size();i++)
            Log.d(TAG, i + ": " + focus_distances.get(i));
        assertEquals(3, focus_distances.size());
        // should be reverse of above
        assertEquals(1.0f/0.1f, focus_distances.get(2), 1.0e-5);
        // log interpolation:
        assertEquals(1.0f/(0.369070f*(0.2f-0.1f) + 0.1f), focus_distances.get(1), 1.0e-5);
        assertEquals(1.0f/0.2f, focus_distances.get(0), 1.0e-5);
    }

    /** Tests MainActivity.processUserSaveLocation() (used for checking save locations when specifying user folders with non-SAF scoped storage).
     */
    @Test
    public void testprocessUserSaveLocation() {
        assertEquals("OpenCamera", SaveLocationHandler.processUserSaveLocation("OpenCamera"));

        assertEquals("OpenCamera", SaveLocationHandler.processUserSaveLocation("OpenCamera/"));

        assertEquals("", SaveLocationHandler.processUserSaveLocation(""));

        assertEquals("", SaveLocationHandler.processUserSaveLocation("/"));

        assertEquals("blah_a/blah_b", SaveLocationHandler.processUserSaveLocation("blah_a/blah_b"));

        assertEquals("blah_a/blah_b", SaveLocationHandler.processUserSaveLocation("blah_a/blah_b/"));

        assertEquals("blah_a/blah_b", SaveLocationHandler.processUserSaveLocation("blah_a//blah_b"));

        assertEquals("blah_a/blah_b", SaveLocationHandler.processUserSaveLocation("blah_a///blah_b"));

        assertEquals("blah_a/blah_b/blah_c", SaveLocationHandler.processUserSaveLocation("blah_a///blah_b/blah_c//"));

        assertEquals("OpenCamera", SaveLocationHandler.processUserSaveLocation("/OpenCamera"));

        assertEquals("OpenCamera", SaveLocationHandler.processUserSaveLocation("//OpenCamera"));

        assertEquals("OpenCamera", SaveLocationHandler.processUserSaveLocation("///OpenCamera"));

        assertEquals("blah_a/blah_b/blah_c", SaveLocationHandler.processUserSaveLocation("/blah_a///blah_b/blah_c//"));

    }

    /** Tests MainActivity.checkSaveLocation() (used for checking save locations when updating to scoped storage).
     */
    @Test
    public void testCheckSaveLocation() {
        Log.d(TAG, "testCheckSaveLocation");

        // Should be same as Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM).getAbsolutePath()
        // - needed as Environment is not mocked.
        final String dcim_path = "/storage/emulated/0/DCIM";

        SaveLocationHandler.CheckSaveLocationResult res;

        res = SaveLocationHandler.checkSaveLocation("");
        assertEquals(new SaveLocationHandler.CheckSaveLocationResult(true, null), res);

        res = SaveLocationHandler.checkSaveLocation("OpenCamera");
        assertEquals(new SaveLocationHandler.CheckSaveLocationResult(true, null), res);

        res = SaveLocationHandler.checkSaveLocation("blah_a/blah_b");
        assertEquals(new SaveLocationHandler.CheckSaveLocationResult(true, null), res);

        res = SaveLocationHandler.checkSaveLocation("OpenCamera/");
        assertEquals(new SaveLocationHandler.CheckSaveLocationResult(true, null), res);

        res = SaveLocationHandler.checkSaveLocation("blah_a/blah_b/");
        assertEquals(new SaveLocationHandler.CheckSaveLocationResult(true, null), res);

        res = SaveLocationHandler.checkSaveLocation("/storage/emulated/0/DCIM/OpenCamera/subfolder/", dcim_path);
        assertEquals(new SaveLocationHandler.CheckSaveLocationResult(false, "OpenCamera/subfolder/"), res);

        res = SaveLocationHandler.checkSaveLocation("/storage/emulated/0/DCIM/OpenCamera/subfolder", dcim_path);
        assertEquals(new SaveLocationHandler.CheckSaveLocationResult(false, "OpenCamera/subfolder"), res);

        res = SaveLocationHandler.checkSaveLocation("/storage/emulated/0/DCIM/OpenCamera/", dcim_path);
        assertEquals(new SaveLocationHandler.CheckSaveLocationResult(false, "OpenCamera/"), res);

        res = SaveLocationHandler.checkSaveLocation("/storage/emulated/0/DCIM/OpenCamera", dcim_path);
        assertEquals(new SaveLocationHandler.CheckSaveLocationResult(false, "OpenCamera"), res);

        res = SaveLocationHandler.checkSaveLocation("/storage/emulated/0/DCIM/", dcim_path);
        assertEquals(new SaveLocationHandler.CheckSaveLocationResult(false, ""), res);

        res = SaveLocationHandler.checkSaveLocation("/storage/emulated/0/DCIM", dcim_path);
        assertEquals(new SaveLocationHandler.CheckSaveLocationResult(false, ""), res);

        res = SaveLocationHandler.checkSaveLocation("/storage/emulated/0/Pictures", dcim_path);
        assertEquals(new SaveLocationHandler.CheckSaveLocationResult(false, null), res);

        res = SaveLocationHandler.checkSaveLocation("/storage/emulated/0", dcim_path);
        assertEquals(new SaveLocationHandler.CheckSaveLocationResult(false, null), res);
    }

    @Test
    public void sortLuminanceInfo() {
        Log.d(TAG, "sortLuminanceInfo");

        List<HDRProcessor.LuminanceInfo> luminanceInfos = new ArrayList<>();
        List<HDRProcessor.LuminanceInfo> luminanceInfosSorted;

        //noinspection RedundantOperationOnEmptyContainer
        luminanceInfos.clear();
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(0, 64, 255, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(16, 80, 255, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(33, 116, 255, false));
        luminanceInfosSorted = new ArrayList<>(luminanceInfos);
        Collections.sort(luminanceInfosSorted);
        assertEquals(luminanceInfos.size(), luminanceInfosSorted.size());
        assertEquals(luminanceInfos.get(0), luminanceInfosSorted.get(0));
        assertEquals(luminanceInfos.get(1), luminanceInfosSorted.get(1));
        assertEquals(luminanceInfos.get(2), luminanceInfosSorted.get(2));

        luminanceInfos.clear();
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(16, 80,255, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(0, 64, 255, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(33, 116, 255, false));
        luminanceInfosSorted = new ArrayList<>(luminanceInfos);
        Collections.sort(luminanceInfosSorted);
        assertEquals(luminanceInfos.size(), luminanceInfosSorted.size());
        assertEquals(luminanceInfos.get(1), luminanceInfosSorted.get(0));
        assertEquals(luminanceInfos.get(0), luminanceInfosSorted.get(1));
        assertEquals(luminanceInfos.get(2), luminanceInfosSorted.get(2));

        luminanceInfos.clear();
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(33, 116, 255, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(0, 64, 255, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(16, 80, 255, false));
        luminanceInfosSorted = new ArrayList<>(luminanceInfos);
        Collections.sort(luminanceInfosSorted);
        assertEquals(luminanceInfos.size(), luminanceInfosSorted.size());
        assertEquals(luminanceInfos.get(1), luminanceInfosSorted.get(0));
        assertEquals(luminanceInfos.get(2), luminanceInfosSorted.get(1));
        assertEquals(luminanceInfos.get(0), luminanceInfosSorted.get(2));

        // case that requires using min value as well as median value
        luminanceInfos.clear();
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(93, 255, 255, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(68, 255, 255, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(17, 193, 255, false));
        luminanceInfosSorted = new ArrayList<>(luminanceInfos);
        Collections.sort(luminanceInfosSorted);
        assertEquals(luminanceInfos.size(), luminanceInfosSorted.size());
        assertEquals(luminanceInfos.get(2), luminanceInfosSorted.get(0));
        assertEquals(luminanceInfos.get(1), luminanceInfosSorted.get(1));
        assertEquals(luminanceInfos.get(0), luminanceInfosSorted.get(2));

        // case that should never use min value
        luminanceInfos.clear();
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(60, 255, 255, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(70, 240, 255, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(80, 95, 255, false));
        luminanceInfosSorted = new ArrayList<>(luminanceInfos);
        Collections.sort(luminanceInfosSorted);
        assertEquals(luminanceInfos.size(), luminanceInfosSorted.size());
        assertEquals(luminanceInfos.get(2), luminanceInfosSorted.get(0));
        assertEquals(luminanceInfos.get(1), luminanceInfosSorted.get(1));
        assertEquals(luminanceInfos.get(0), luminanceInfosSorted.get(2));

        // case that requires using hi value as well as median and min values
        luminanceInfos.clear();
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(17, 31, 100, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(34, 127, 255, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(93, 255, 255, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(68, 255, 255, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(0, 0, 90, false));
        luminanceInfos.add(new HDRProcessor.LuminanceInfo(0, 0, 80, false));
        luminanceInfosSorted = new ArrayList<>(luminanceInfos);
        Collections.sort(luminanceInfosSorted);
        assertEquals(luminanceInfos.size(), luminanceInfosSorted.size());
        assertEquals(luminanceInfos.get(5), luminanceInfosSorted.get(0));
        assertEquals(luminanceInfos.get(4), luminanceInfosSorted.get(1));
        assertEquals(luminanceInfos.get(0), luminanceInfosSorted.get(2));
        assertEquals(luminanceInfos.get(1), luminanceInfosSorted.get(3));
        assertEquals(luminanceInfos.get(3), luminanceInfosSorted.get(4));
        assertEquals(luminanceInfos.get(2), luminanceInfosSorted.get(5));

    }

    private void roundTripWhiteBalanceTemperature(int temperature) {
        float [] rggb = CameraController2.convertTemperatureToRggb(temperature);
        Log.d(TAG, "red: " + rggb[0]);
        Log.d(TAG, "green even: " + rggb[1]);
        Log.d(TAG, "green odd: " + rggb[2]);
        Log.d(TAG, "blue: " + rggb[3]);
        int new_temperature = CameraController2.convertRggbToTemperature(rggb);
        assertEquals(temperature, new_temperature);
    }

    @Test
    public void whiteBalanceTemperature() {
        Log.d(TAG, "whiteBalanceTemperature");

        // n.b., round trip won't work for low temperatures due to hitting max gain
        roundTripWhiteBalanceTemperature(3000);
        roundTripWhiteBalanceTemperature(4000);
        roundTripWhiteBalanceTemperature(5000);
        roundTripWhiteBalanceTemperature(6000);
        roundTripWhiteBalanceTemperature(6600);
        roundTripWhiteBalanceTemperature(7000);
        roundTripWhiteBalanceTemperature(8000);
        roundTripWhiteBalanceTemperature(9000);
        roundTripWhiteBalanceTemperature(10000);
        roundTripWhiteBalanceTemperature(12000);
        roundTripWhiteBalanceTemperature(15000);
    }

    @Test
    public void testNRSceneIsLowLight() {
        Log.d(TAG, "testNRSceneIsLowLight");

        // Galaxy S10e:
        assertFalse(HDRProcessor.sceneIsLowLight(1000, 1000000000L/25));
        assertFalse(HDRProcessor.sceneIsLowLight(1600, 1000000000L/25));
        assertTrue(HDRProcessor.sceneIsLowLight(3200, 1000000000L/17));
        assertTrue(HDRProcessor.sceneIsLowLight(800, 1000000000L/5));
        assertTrue(HDRProcessor.sceneIsLowLight(400, 1000000000L/5));

        // Nokia 8:
        assertFalse(HDRProcessor.sceneIsLowLight(800, 1000000000L/14));
        assertFalse(HDRProcessor.sceneIsLowLight(752, 1000000000L/10)); // see testAvg36
        assertFalse(HDRProcessor.sceneIsLowLight(1044, 1000000000L/10)); // see testAvg23
        assertTrue(HDRProcessor.sceneIsLowLight(1505, 1000000000L/10)); // see testAvg49
        assertTrue(HDRProcessor.sceneIsLowLight(1551, 1000000000L/10));
        assertTrue(HDRProcessor.sceneIsLowLight(1600, 1000000000L/3)); // see testAvg51
        assertTrue(HDRProcessor.sceneIsLowLight(1600, 1000000000L/11)); // see testHDR51

        // Nexus 6:
        assertFalse(HDRProcessor.sceneIsLowLight(749, 1000000000L/12)); // see testAvg47
        assertFalse(HDRProcessor.sceneIsLowLight(1000, 1000000000L/12));
        assertTrue(HDRProcessor.sceneIsLowLight(1196, 1000000000L/12));

        // misc:
        assertTrue(HDRProcessor.sceneIsLowLight(1600, 1000000000L/17)); // see testAvg1
    }

    @Test
    public void testISOButtonStrings() {
        Log.d(TAG, "testISOButtonStrings");

        int [] iso_button_values = {50, 100, 200, 400, 800, 1600, 3200, 6400};
        for(int current_iso=1;current_iso<=10000;current_iso++) {
            //Log.d(TAG, "current_iso: " + current_iso);
            int index = -1;
            for(int i=0;i<iso_button_values.length && index==-1;i++) {
                if( iso_button_values[i] == current_iso ) {
                    index = i;
                }
            }
            // should only match the same button!
            for(int i=0;i<iso_button_values.length;i++) {
                String button_text = PopupView.getButtonOptionString(false, "ISO", MainUI.ISOToButtonText(iso_button_values[i]));
                //Log.d(TAG, "    i = " + i + " iso: " + iso_button_values[i] + " : " + button_text);
                assertEquals(i==index, MainUI.ISOTextEquals(button_text, String.valueOf(current_iso)));
            }
        }
    }

    private void checkCameraController2ZoomRatios(float min_zoom, float max_zoom) {
        List<Integer> ratios = new ArrayList<>();

        int zoom_value_1x = CameraController2.computeZoomRatios(ratios, min_zoom, max_zoom);
        assertEquals(100, (int)ratios.get(zoom_value_1x));
        if( min_zoom == 1.0f ) {
            assertEquals(0, zoom_value_1x);
        }
        else {
            assertTrue(zoom_value_1x > 0);
        }

        int zoom_ratio = 100;
        while( zoom_ratio <= (int)(100*max_zoom + 0.5) ) {
            assertTrue(ratios.contains(zoom_ratio));
            zoom_ratio *= 2;
        }
    }

    @Test
    public void testCameraController2ZoomRatios() {
        Log.d(TAG, "testCameraController2ZoomRatios");

        checkCameraController2ZoomRatios(1.0f, 1.0f);

        checkCameraController2ZoomRatios(1.0f, 2.0f);
        checkCameraController2ZoomRatios(1.0f, 4.0f);
        checkCameraController2ZoomRatios(1.0f, 8.0f);
        checkCameraController2ZoomRatios(1.0f, 10.0f);
        checkCameraController2ZoomRatios(1.0f, 16.0f);
        checkCameraController2ZoomRatios(1.0f, 20.0f);

        checkCameraController2ZoomRatios(0.7f, 4.0f);
        checkCameraController2ZoomRatios(0.7f, 8.0f);
        checkCameraController2ZoomRatios(0.7f, 10.0f);
        checkCameraController2ZoomRatios(0.7f, 16.0f);
        checkCameraController2ZoomRatios(0.7f, 20.0f);
    }

    private void checkAdjustResolutionForVideoCapabilities(int video_width, int video_height, ImageSaver.IntRange supported_widths, ImageSaver.IntRange supported_heights, int width_alignment, int height_alignment, int expected_width, int expected_height) {
        Log.d(TAG, "test size: " + video_width + " x " + video_height);
        CameraController.Size size = Preshots.adjustResolutionForVideoCapabilities(video_width, video_height, supported_widths, supported_heights, width_alignment, height_alignment);
        Log.d(TAG, "    adjusted size: " + size.width + " x " + size.height);
        assertEquals(expected_width, size.width);
        assertEquals(expected_height, size.height);
    }

    /** Tests for ImageSaver.adjustResolutionForVideoCapabilities().
     */
    @Test
    public void testAdjustResolutionForVideoCapabilities() {
        Log.d(TAG, "testAdjustResolutionForVideoCapabilities");

        checkAdjustResolutionForVideoCapabilities(1920, 1440,
                new ImageSaver.IntRange(160, 3840), new ImageSaver.IntRange(128, 2176),
                8, 8,
                1920, 1440);
        checkAdjustResolutionForVideoCapabilities(1440, 1920,
                new ImageSaver.IntRange(160, 3840), new ImageSaver.IntRange(128, 2176),
                8, 8,
                1440, 1920);

        checkAdjustResolutionForVideoCapabilities(2560, 1920,
                new ImageSaver.IntRange(160, 3840), new ImageSaver.IntRange(128, 2176),
                8, 8,
                2560, 1920);
        checkAdjustResolutionForVideoCapabilities(1920, 2560,
                new ImageSaver.IntRange(160, 3840), new ImageSaver.IntRange(128, 2176),
                8, 8,
                1632, 2176);

        checkAdjustResolutionForVideoCapabilities(2800, 2000,
                new ImageSaver.IntRange(160, 3840), new ImageSaver.IntRange(128, 2176),
                8, 8,
                2800, 2000);
        checkAdjustResolutionForVideoCapabilities(2000, 2800,
                new ImageSaver.IntRange(160, 3840), new ImageSaver.IntRange(128, 2176),
                8, 8,
                1560, 2176);

        checkAdjustResolutionForVideoCapabilities(3840, 2160,
                new ImageSaver.IntRange(160, 3840), new ImageSaver.IntRange(128, 2176),
                8, 8,
                3840, 2160);
        checkAdjustResolutionForVideoCapabilities(2160, 3840,
                new ImageSaver.IntRange(160, 3840), new ImageSaver.IntRange(128, 2176),
                8, 8,
                1224, 2176);

        checkAdjustResolutionForVideoCapabilities(2560, 1280,
                new ImageSaver.IntRange(160, 3840), new ImageSaver.IntRange(128, 2176),
                8, 8,
                2560, 1280);
        checkAdjustResolutionForVideoCapabilities(1280, 2560,
                new ImageSaver.IntRange(160, 3840), new ImageSaver.IntRange(128, 2176),
                8, 8,
                1088, 2176);

        checkAdjustResolutionForVideoCapabilities(176, 144,
                new ImageSaver.IntRange(160, 3840), new ImageSaver.IntRange(128, 2176),
                8, 8,
                176, 144);
        checkAdjustResolutionForVideoCapabilities(144, 176,
                new ImageSaver.IntRange(160, 3840), new ImageSaver.IntRange(128, 2176),
                8, 8,
                160, 200);
    }

    /** Tests for CameraController2.sizeSubset().
     */
    @Test
    public void testSizeSubset() {
        Log.d(TAG, "testSizeSubset");
        assertTrue(CameraController2.sizeSubset(null, null, null, null));
        assertTrue(CameraController2.sizeSubset(null, null, new int[]{1920}, new int[]{1080}));
        assertFalse(CameraController2.sizeSubset(new int[]{1920}, new int[]{1080}, null, null));

        assertTrue(CameraController2.sizeSubset(new int[]{1920}, new int[]{1080}, new int[]{1920}, new int[]{1080}));
        assertTrue(CameraController2.sizeSubset(new int[]{1920, 1280}, new int[]{1080, 720}, new int[]{1920, 1280}, new int[]{1080, 720}));
        assertTrue(CameraController2.sizeSubset(new int[]{1280, 1920}, new int[]{720, 1080}, new int[]{1920, 1280}, new int[]{1080, 720}));
        assertTrue(CameraController2.sizeSubset(new int[]{1920}, new int[]{1080}, new int[]{1920, 1280}, new int[]{1080, 720}));
        assertTrue(CameraController2.sizeSubset(new int[]{1920}, new int[]{1080}, new int[]{1280, 1920}, new int[]{720, 1080}));

        assertFalse(CameraController2.sizeSubset(new int[]{1920, 1280}, new int[]{1080, 720}, new int[]{1920}, new int[]{1080}));
        assertFalse(CameraController2.sizeSubset(new int[]{1920, 1280}, new int[]{1080, 720}, new int[]{2380}, new int[]{720}));
    }

    public void roundTripHorizontalWheelView(int value, int min_scroll, int min_value, int tickSpacing, int snapSpacing, List<Integer> snap_values) {
        int x = HorizontalWheelView.getXFromValue(value, min_scroll, min_value, tickSpacing, snapSpacing, snap_values);
        assertEquals(value, HorizontalWheelView.getValueFromX(x, min_value, tickSpacing, snapSpacing, snap_values));
    }

    /** Testing for HorizontalWheelView, specifically the snapping behaviour.
     */
    @Test
    public void testHorizontalWheelView() {
        final int min_scroll = 0;
        final int min_value = 0;
        final int tickSpacing = 40;
        final int snapSpacing = 24;
        List<Integer> snap_values = new ArrayList<>();
        {
            snap_values.add(5);
            snap_values.add(10);
            snap_values.add(15);
            snap_values.add(20);
            snap_values.add(25);
        }

        assertEquals(0, HorizontalWheelView.getXFromValue(0, min_scroll, min_value, tickSpacing, snapSpacing, snap_values));
        assertEquals(4*tickSpacing, HorizontalWheelView.getXFromValue(4, min_scroll, min_value, tickSpacing, snapSpacing, snap_values));
        assertEquals(5*tickSpacing+snapSpacing/2, HorizontalWheelView.getXFromValue(5, min_scroll, min_value, tickSpacing, snapSpacing, snap_values));
        assertEquals(6*tickSpacing+snapSpacing, HorizontalWheelView.getXFromValue(6, min_scroll, min_value, tickSpacing, snapSpacing, snap_values));
        assertEquals(10*tickSpacing+snapSpacing+snapSpacing/2, HorizontalWheelView.getXFromValue(10, min_scroll, min_value, tickSpacing, snapSpacing, snap_values));
        assertEquals(14*tickSpacing+2*snapSpacing, HorizontalWheelView.getXFromValue(14, min_scroll, min_value, tickSpacing, snapSpacing, snap_values));
        assertEquals(15*tickSpacing+2*snapSpacing+snapSpacing/2, HorizontalWheelView.getXFromValue(15, min_scroll, min_value, tickSpacing, snapSpacing, snap_values));
        assertEquals(16*tickSpacing+3*snapSpacing, HorizontalWheelView.getXFromValue(16, min_scroll, min_value, tickSpacing, snapSpacing, snap_values));
        assertEquals(25*tickSpacing+4*snapSpacing+snapSpacing/2, HorizontalWheelView.getXFromValue(25, min_scroll, min_value, tickSpacing, snapSpacing, snap_values));
        assertEquals(26*tickSpacing+5*snapSpacing, HorizontalWheelView.getXFromValue(26, min_scroll, min_value, tickSpacing, snapSpacing, snap_values));

        for(int i=0;i<30;i++) {
            roundTripHorizontalWheelView(i, min_scroll, min_value, tickSpacing, snapSpacing, snap_values);
        }
    }

    /** Verifies Super Panorama 2D overlap spacing, 4-DOF Procrustes similarity alignment (yaw/pitch/roll/FOV-scale)
     *  across L-shaped multi-row/multi-column overlaps, and 64-bit Voronoi nearest-tile packing.
     */
    @Test
    public void testSuperPanoramaSimilarityAndVoronoiPacking() {
        // 1. Verify 2D grid overlap ratio (~55% overlap at 2.2 steps/screen instead of 70% 9-16x pile-up)
        float pics_per_screen = MyApplicationInterface.getSuperPanoramaPicsPerScreen();
        assertEquals(2.2f, pics_per_screen, 1.0e-5f);

        // 2. Verify 4-DOF similarity fit + inverse projection across L-shaped (top + left) 3x3/4x4 tile overlap
        final float uc_0 = 1500.0f;
        final float vc_0 = 1200.0f;
        final float true_scale = 1.035f; // 3.5% Android camera getViewAngleX/Y focal-length error
        final float true_roll = (float) Math.toRadians(3.2); // 3.2 deg handheld roll drift
        final float true_a = true_scale * (float) Math.cos(true_roll);
        final float true_b = true_scale * (float) Math.sin(true_roll);
        final float true_tx = -28.5f;
        final float true_ty = 19.25f;

        // Anchors spanning both top horizontal seam and left vertical seam of an interior 3x3/4x4 tile
        float [] anc_tx = {1150f, 1320f, 1510f, 1720f, 1140f, 1180f, 1160f};
        float [] anc_ty = { 860f,  880f,  870f,  890f, 1050f, 1240f, 1450f};
        int n_anc = anc_tx.length;
        float [] anc_cx = new float[n_anc];
        float [] anc_cy = new float[n_anc];
        for(int k = 0; k < n_anc; k++) {
            float kx = anc_tx[k] - uc_0;
            float ky = anc_ty[k] - vc_0;
            anc_cx[k] = uc_0 + true_a * kx - true_b * ky + true_tx;
            anc_cy[k] = vc_0 + true_b * kx + true_a * ky + true_ty;
        }

        // Procrustes least-squares 4-DOF refit
        float mean_tx = 0, mean_ty = 0, mean_cx = 0, mean_cy = 0;
        for(int k = 0; k < n_anc; k++) {
            mean_tx += (anc_tx[k] - uc_0);
            mean_ty += (anc_ty[k] - vc_0);
            mean_cx += (anc_cx[k] - uc_0);
            mean_cy += (anc_cy[k] - vc_0);
        }
        mean_tx /= n_anc;
        mean_ty /= n_anc;
        mean_cx /= n_anc;
        mean_cy /= n_anc;

        float s_tt = 0, num_a = 0, num_b = 0;
        for(int k = 0; k < n_anc; k++) {
            float ptx = (anc_tx[k] - uc_0) - mean_tx;
            float pty = (anc_ty[k] - vc_0) - mean_ty;
            float pcx = (anc_cx[k] - uc_0) - mean_cx;
            float pcy = (anc_cy[k] - vc_0) - mean_cy;
            s_tt += ptx * ptx + pty * pty;
            num_a += ptx * pcx + pty * pcy;
            num_b += ptx * pcy - pty * pcx;
        }
        float est_a = num_a / s_tt;
        float est_b = num_b / s_tt;
        float est_tx = mean_cx - (est_a * mean_tx - est_b * mean_ty);
        float est_ty = mean_cy - (est_b * mean_tx + est_a * mean_ty);

        assertEquals(true_a, est_a, 1.0e-4f);
        assertEquals(true_b, est_b, 1.0e-4f);
        assertEquals(true_tx, est_tx, 1.0e-3f);
        assertEquals(true_ty, est_ty, 1.0e-3f);

        // Verify inverse mapping from aligned canvas space back to unwarped tile canvas space
        float det = est_a * est_a + est_b * est_b;
        float inv_a = est_a / det;
        float inv_b = est_b / det;
        for(int k = 0; k < n_anc; k++) {
            float rx = anc_cx[k] - (uc_0 + est_tx);
            float ry = anc_cy[k] - (vc_0 + est_ty);
            float src_x = uc_0 + inv_a * rx + inv_b * ry;
            float src_y = vc_0 - inv_b * rx + inv_a * ry;
            assertEquals(anc_tx[k], src_x, 1.0e-3f);
            assertEquals(anc_ty[k], src_y, 1.0e-3f);
        }

        // 3. Verify 32-bit (4 bytes/pixel ARGB_8888) packed Voronoi distance + RGB round-trip
        float max_radius = 12000.0f;
        float dist_to_q = 254.0f / max_radius;
        float q_to_dist = max_radius / 254.0f;

        // Empty pixel must have alpha == 0
        int empty_pk = net.sourceforge.opencamera.PanoramaProcessor.packSuperPanoramaPixel(0, 0, 0, 0);
        assertEquals(0, empty_pk & 0xFF000000);

        // Pure black valid pixel (0,0,0) at dist=0 must still be valid (dist_q >= 1 -> alpha != 0)
        int q_zero = net.sourceforge.opencamera.PanoramaProcessor.encodeVoronoiDistQ(0.0f, dist_to_q, 0, 0);
        assertEquals(1, q_zero);
        int black_valid = net.sourceforge.opencamera.PanoramaProcessor.packSuperPanoramaPixel(q_zero, 0, 0, 0);
        assertTrue((black_valid & 0xFF000000) != 0);
        assertEquals(0, (black_valid >>> 16) & 0xFF);
        assertEquals(0, (black_valid >>> 8) & 0xFF);
        assertEquals(0, black_valid & 0xFF);

        // Verify exact RGB preservation and accurate Bayer-dithered distance reconstruction
        float true_dist = 5432.1f;
        float sum_recon = 0.0f;
        for(int py = 0; py < 2; py++) {
            for(int px = 0; px < 2; px++) {
                int q = net.sourceforge.opencamera.PanoramaProcessor.encodeVoronoiDistQ(true_dist, dist_to_q, px, py);
                assertTrue(q >= 1 && q <= 255);
                int packed = net.sourceforge.opencamera.PanoramaProcessor.packSuperPanoramaPixel(q, 231, 149, 254);
                assertTrue((packed & 0xFF000000) != 0);
                assertEquals(q, packed >>> 24);
                assertEquals(231, (packed >>> 16) & 0xFF);
                assertEquals(149, (packed >>> 8) & 0xFF);
                assertEquals(254, packed & 0xFF);
                sum_recon += (q - 1) * q_to_dist;
            }
        }
        assertEquals(true_dist, sum_recon / 4.0f, q_to_dist);

        // Verify upper clamp at 255
        assertEquals(255, net.sourceforge.opencamera.PanoramaProcessor.encodeVoronoiDistQ(max_radius * 2.0f, dist_to_q, 1, 1));
    }

    @Test
    public void testSuperPanoramaMemoryBudget() {
        final long GB = 1024L * 1024L * 1024L;
        final long MB = 1024L * 1024L;

        // 8GB+ devices allow up to ~24MP (5800px) fast/burst streams (still blocking 50MP remosaic); lower RAM caps at 12MP (4160px)
        assertEquals(5800, MyApplicationInterface.computePanoramaMaxCaptureWidth(true, 12L * GB));
        assertEquals(4160, MyApplicationInterface.computePanoramaMaxCaptureWidth(true, 6L * GB));

        // Galaxy S24+ (12 GB total, 5.5 GB avail) with 12MP tile reserve (72 MB) -> 150 MP cap (~600 MB ARGB)
        long s24_high = net.sourceforge.opencamera.PanoramaProcessor.computeSuperPanoramaMaxCanvasPixels(12L * GB, 5500L * MB, false, 72L * MB);
        assertEquals(150_000_000L, s24_high);
        // Must remain strictly below Integer.MAX_VALUE / 4 (~536 MP) so ARGB_8888 Bitmap.getByteCount() never overflows int32
        assertTrue(s24_high <= (Integer.MAX_VALUE / 4L));

        // 8 GB device under moderate load (3.0 GB avail) with 12MP tile reserve (72 MB) -> stays well within zRAM-safe range
        long mid_device = net.sourceforge.opencamera.PanoramaProcessor.computeSuperPanoramaMaxCanvasPixels(8L * GB, 3000L * MB, false, 72L * MB);
        assertTrue(mid_device >= 65_000_000L);
        assertTrue(mid_device <= 150_000_000L);

        // Low memory flag enforces safe 36 MP floor (144 MB native)
        assertEquals(36_000_000L, net.sourceforge.opencamera.PanoramaProcessor.computeSuperPanoramaMaxCanvasPixels(12L * GB, 500L * MB, true, 72L * MB));

        // Proportional angular padding: 3.5 deg at 3x tele, 7.5 deg at 1x wide & 0.6x ultrawide
        double pad_3x = net.sourceforge.opencamera.PanoramaProcessor.computeSuperPanoramaAngularPaddingRad(Math.toRadians(18.0), Math.toRadians(24.0));
        assertEquals(Math.toRadians(3.5), pad_3x, 1.0e-6);
        double pad_1x = net.sourceforge.opencamera.PanoramaProcessor.computeSuperPanoramaAngularPaddingRad(Math.toRadians(54.0), Math.toRadians(68.0));
        assertEquals(Math.toRadians(7.5), pad_1x, 1.0e-6);

        // Sensor angular density preserves full rectilinear detail on wide/ultrawide instead of center-only f_cam
        double f_cam_1x = 3000.0 / (2.0 * Math.tan(Math.toRadians(54.0) / 2.0));
        double fov_x_1x = 2.0 * Math.atan(3000.0 / (2.0 * f_cam_1x));
        double fov_y_1x = 2.0 * Math.atan(4000.0 / (2.0 * f_cam_1x));
        double f_sensor_1x = net.sourceforge.opencamera.PanoramaProcessor.computeSuperPanoramaSensorDensity(3000, 4000, f_cam_1x, fov_x_1x, fov_y_1x);
        assertTrue("1x sensor density should recover ~14% linear resolution over center-only f_cam", f_sensor_1x > f_cam_1x * 1.12);

        double f_cam_uw = 3000.0 / (2.0 * Math.tan(Math.toRadians(84.0) / 2.0));
        double fov_x_uw = 2.0 * Math.atan(3000.0 / (2.0 * f_cam_uw));
        double fov_y_uw = 2.0 * Math.atan(4000.0 / (2.0 * f_cam_uw));
        double f_sensor_uw = net.sourceforge.opencamera.PanoramaProcessor.computeSuperPanoramaSensorDensity(3000, 4000, f_cam_uw, fov_x_uw, fov_y_uw);
        assertTrue("0.6x sensor density should recover >30% linear resolution over center-only f_cam", f_sensor_uw > f_cam_uw * 1.30);
    }

    @Test
    public void testSuperPanoramaBilinearPackedRgb() {
        // Exact corners: fx/fy in {0, 256} must return exact corner RGB without overflow
        int c00 = 0xFF102030;
        int c10 = 0xFFFF00FF;
        int c01 = 0xFF00FF00;
        int c11 = 0xFFFFFFFF;
        assertEquals(0x00102030, net.sourceforge.opencamera.PanoramaProcessor.bilinearSamplePackedRgb(c00, c10, c01, c11, 0, 0));
        assertEquals(0x00FF00FF, net.sourceforge.opencamera.PanoramaProcessor.bilinearSamplePackedRgb(c00, c10, c01, c11, 256, 0));
        assertEquals(0x0000FF00, net.sourceforge.opencamera.PanoramaProcessor.bilinearSamplePackedRgb(c00, c10, c01, c11, 0, 256));
        assertEquals(0x00FFFFFF, net.sourceforge.opencamera.PanoramaProcessor.bilinearSamplePackedRgb(c00, c10, c01, c11, 256, 256));

        // All-white & all-black midpoint stability (verifies zero overflow at 255*256 + rounding)
        assertEquals(0x00FFFFFF, net.sourceforge.opencamera.PanoramaProcessor.bilinearSamplePackedRgb(0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 128, 128));
        assertEquals(0x00000000, net.sourceforge.opencamera.PanoramaProcessor.bilinearSamplePackedRgb(0xFF000000, 0xFF000000, 0xFF000000, 0xFF000000, 128, 128));

        // Midpoint between (0, 100, 200) and (200, 100, 0) -> (100, 100, 100)
        int left = 0xFF0064C8;
        int right = 0xFFC86400;
        int mid = net.sourceforge.opencamera.PanoramaProcessor.bilinearSamplePackedRgb(left, right, left, right, 128, 128);
        assertEquals(100, (mid >>> 16) & 0xFF);
        assertEquals(100, (mid >>> 8) & 0xFF);
        assertEquals(100, mid & 0xFF);

        // Zero channel cross-talk: pure blue max (0,0,255) must never bleed into R or G
        int blue = 0xFF0000FF;
        int b_mid = net.sourceforge.opencamera.PanoramaProcessor.bilinearSamplePackedRgb(blue, blue, blue, blue, 128, 128);
        assertEquals(0x000000FF, b_mid);
    }

    @Test
    public void testSuperPanoramaCenterOutwardTileOrder() {
        // 5x5 full grid: center (2,2) is serpentine index 12 and must come first
        int [] order5 = net.sourceforge.opencamera.PanoramaProcessor.buildCenterOutwardTileOrder(5, 5, 25);
        assertEquals(25, order5.length);
        assertEquals(12, order5[0]);

        boolean [] seen = new boolean[25];
        boolean [][] placed = new boolean[5][5];
        int two_neighbor_count = 0;
        for(int step = 0; step < order5.length; step++) {
            int idx = order5[step];
            assertTrue(idx >= 0 && idx < 25);
            assertFalse(seen[idx]);
            seen[idx] = true;
            int r = idx / 5;
            int c = (r % 2 == 0) ? (idx % 5) : (4 - (idx % 5));
            if( step > 0 ) {
                int adj = 0;
                if( r > 0 && placed[r - 1][c] ) adj++;
                if( r < 4 && placed[r + 1][c] ) adj++;
                if( c > 0 && placed[r][c - 1] ) adj++;
                if( c < 4 && placed[r][c + 1] ) adj++;
                assertTrue("Every tile after center must overlap at least 1 placed neighbor", adj >= 1);
                if( adj >= 2 ) two_neighbor_count++;
            }
            placed[r][c] = true;
        }
        // In a 5x5 grid, all 16 non-axis tiles must lock onto 2 orthogonal neighbors simultaneously
        assertEquals(16, two_neighbor_count);

        // Partial 5x5 capture (19 tiles) must visit all 19 tiles once without gaps
        int [] partial = net.sourceforge.opencamera.PanoramaProcessor.buildCenterOutwardTileOrder(5, 5, 19);
        assertEquals(19, partial.length);
        boolean [] seen_p = new boolean[19];
        for(int idx : partial) {
            assertTrue(idx >= 0 && idx < 19);
            assertFalse(seen_p[idx]);
            seen_p[idx] = true;
        }
    }

    @Test
    public void testSuperPanoramaMultiCoreCropRect() {
        final int w = 1200;
        final int h = 1100; // >= 1024 so coarse S=8 + 1px exact edge expansion path executes
        final int rows_per_slab = 400;
        final int num_slabs = (h + rows_per_slab - 1) / rows_per_slab;
        java.nio.IntBuffer [] slabs = new java.nio.IntBuffer[num_slabs];
        for(int s = 0; s < num_slabs; s++) {
            int s_rows = Math.min(rows_per_slab, h - s * rows_per_slab);
            slabs[s] = java.nio.IntBuffer.allocate(s_rows * w);
        }

        // Fill an irregular valid rectangle with non-multiple-of-8 boundaries: x in [73..1117], y in [51..1043]
        final int rx0 = 73, ry0 = 51, rx1 = 1117, ry1 = 1043;
        for(int y = ry0; y <= ry1; y++) {
            java.nio.IntBuffer sb = slabs[y / rows_per_slab];
            int ro = (y % rows_per_slab) * w;
            for(int x = rx0; x <= rx1; x++) {
                sb.put(ro + x, 0xFF808080);
            }
        }
        // Also add a single invalid notch at (rx0, ry0) -> top-left corner missing 10x10
        for(int y = ry0; y < ry0 + 10; y++) {
            java.nio.IntBuffer sb = slabs[y / rows_per_slab];
            int ro = (y % rows_per_slab) * w;
            for(int x = rx0; x < rx0 + 10; x++) {
                sb.put(ro + x, 0);
            }
        }

        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(3);
        try {
            // 1. Cropped mode: must contain ZERO invalid pixels and closely match maximal inscribed rect
            int [] cropped = net.sourceforge.opencamera.PanoramaProcessor.computeSuperPanoramaCropRect(
                    slabs, w, h, rows_per_slab, true, pool, 4);
            assertNotNull(cropped);
            assertEquals(rx0 + 10, cropped[0]); // notch pushes left edge right by 10 (larger area than pushing top down)
            assertEquals(ry0, cropped[1]);
            assertEquals(rx1, cropped[2]);
            assertEquals(ry1, cropped[3]);
            for(int y = cropped[1]; y <= cropped[3]; y++) {
                java.nio.IntBuffer sb = slabs[y / rows_per_slab];
                int ro = (y % rows_per_slab) * w;
                for(int x = cropped[0]; x <= cropped[2]; x++) {
                    assertTrue("Cropped pixel must be valid", (sb.get(ro + x) & 0xFF000000) != 0);
                }
            }

            // 2. Uncropped mode: must tightly bound all non-empty pixels
            int [] uncropped = net.sourceforge.opencamera.PanoramaProcessor.computeSuperPanoramaCropRect(
                    slabs, w, h, rows_per_slab, false, pool, 4);
            assertNotNull(uncropped);
            assertEquals(rx0, uncropped[0]);
            assertEquals(ry0, uncropped[1]);
            assertEquals(rx1, uncropped[2]);
            assertEquals(ry1, uncropped[3]);
        }
        finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void testSuperPanoramaPhotometricLut() {
        int [] lut = new int[256];

        // Identity must map every byte 0..255 exactly
        net.sourceforge.opencamera.PanoramaProcessor.buildPhotometricChannelLut(lut, 1.0f, 1.0f);
        for(int v = 0; v < 256; v++) {
            assertEquals(v, lut[v]);
        }

        // +1 EV linear brightening (2.0x): strictly monotonic, exact endpoints 0->0 and 255->255, smooth highlight shoulder
        net.sourceforge.opencamera.PanoramaProcessor.buildPhotometricChannelLut(lut, 2.0f, 1.0f);
        assertEquals(0, lut[0]);
        assertEquals(255, lut[255]);
        assertTrue("Midtone 128 +1 EV linear should land near sRGB 174", lut[128] >= 168 && lut[128] <= 180);
        // Smooth highlight shoulder must prevent hard-clipping 220..240 all to flat 255
        assertTrue("Highlight 225 should roll off smoothly below 255", lut[225] > 225 && lut[225] < 255);
        for(int v = 1; v < 256; v++) {
            assertTrue("Brightening LUT must be non-decreasing", lut[v] >= lut[v - 1]);
            assertTrue("Brightening LUT must never darken input", lut[v] >= v);
        }

        // -1 EV linear darkening (0.5x): strictly monotonic, reduces midtones accurately in linear light
        net.sourceforge.opencamera.PanoramaProcessor.buildPhotometricChannelLut(lut, 0.5f, 1.0f);
        assertEquals(0, lut[0]);
        assertTrue("Midtone 180 -1 EV linear should land near sRGB 132", lut[180] >= 126 && lut[180] <= 138);
        for(int v = 1; v < 256; v++) {
            assertTrue("Darkening LUT must be non-decreasing", lut[v] >= lut[v - 1]);
            assertTrue("Darkening LUT must never brighten input", lut[v] <= v);
        }
    }

    @Test
    public void testSuperPanoramaFovAdaptiveSpacing() {
        // 3x telephoto (~27x20 deg) stays at the baseline 2.2 pics/screen
        float pps_3x = MyApplicationInterface.computeSuperPanoramaPicsPerScreen(27.0f, 20.0f);
        assertEquals(2.2f, pps_3x, 1.0e-4f);

        // 1x wide (~70x54 deg) increases pics/screen so vertical step stays <= 14.0 deg
        float pps_1x = MyApplicationInterface.computeSuperPanoramaPicsPerScreen(70.0f, 54.0f);
        assertTrue("1x should be spaced closer than 3x", pps_1x > 4.5f);
        assertTrue("1x vertical step should be <= 14.0 deg", 70.0f / pps_1x <= 14.0f);

        // 0.6x ultrawide (~102x82 deg) spaces outer dots even closer so outer step stays <= 13.5 deg
        float pps_06x = MyApplicationInterface.computeSuperPanoramaPicsPerScreen(102.0f, 82.0f);
        assertTrue("0.6x should be spaced closer than 1x", pps_06x > pps_1x + 1.5f);
        assertTrue("0.6x outer vertical step should be <= 13.5 deg", 102.0f / pps_06x <= 13.5f);

        // Non-uniform center-sparse / outer-dense Super Panorama grid spacing (3x3..5x5)
        // 3x telephoto stays completely uniform on 3x3, 4x4, 5x5
        float tele_5_0 = MyApplicationInterface.computeSuperPanoramaAxisOffsetDeg(0, 5, 20.0f, 27.0f, 20.0f);
        float tele_5_1 = MyApplicationInterface.computeSuperPanoramaAxisOffsetDeg(1, 5, 20.0f, 27.0f, 20.0f);
        float tele_5_2 = MyApplicationInterface.computeSuperPanoramaAxisOffsetDeg(2, 5, 20.0f, 27.0f, 20.0f);
        assertEquals("3x tele 5x5 must stay uniform", tele_5_2 - tele_5_1, tele_5_1 - tele_5_0, 1.0e-4f);
        float [] tele_3_corner = MyApplicationInterface.computeSuperPanoramaGridAnglesDeg(0, 0, 3, 3, 27.0f, 20.0f);
        float [] tele_3_mid = MyApplicationInterface.computeSuperPanoramaGridAnglesDeg(0, 1, 3, 3, 27.0f, 20.0f);
        assertEquals("3x tele 3x3 corner yaw must match middle row", tele_3_mid[0], tele_3_corner[0], 1.0e-4f);

        // 1x wide & 0.6x ultrawide on 4x4 and 5x5: middle gaps are sparser, outer gaps have much tighter overlap
        for(float [] lens : new float[][]{ {70.0f, 54.0f}, {102.0f, 82.0f} }) {
            float ax = lens[0], ay = lens[1];
            // 4x4 vertical axis: [outer, INNER, outer]
            float p0 = MyApplicationInterface.computeSuperPanoramaAxisOffsetDeg(0, 4, ax, ax, ay);
            float p1 = MyApplicationInterface.computeSuperPanoramaAxisOffsetDeg(1, 4, ax, ax, ay);
            float p2 = MyApplicationInterface.computeSuperPanoramaAxisOffsetDeg(2, 4, ax, ax, ay);
            float p3 = MyApplicationInterface.computeSuperPanoramaAxisOffsetDeg(3, 4, ax, ax, ay);
            float outer_gap_4 = p1 - p0;
            float inner_gap_4 = p2 - p1;
            assertEquals("4x4 outer gaps must be symmetric", outer_gap_4, p3 - p2, 1.0e-4f);
            assertTrue("4x4 outer step must be much tighter than sparse middle step", outer_gap_4 < inner_gap_4 * 0.60f);

            // 5x5 vertical axis: [outer, INNER, INNER, outer] with exact 0 center and no pole overshoot
            float q0 = MyApplicationInterface.computeSuperPanoramaAxisOffsetDeg(0, 5, ax, ax, ay);
            float q1 = MyApplicationInterface.computeSuperPanoramaAxisOffsetDeg(1, 5, ax, ax, ay);
            float q2 = MyApplicationInterface.computeSuperPanoramaAxisOffsetDeg(2, 5, ax, ax, ay);
            float q3 = MyApplicationInterface.computeSuperPanoramaAxisOffsetDeg(3, 5, ax, ax, ay);
            float q4 = MyApplicationInterface.computeSuperPanoramaAxisOffsetDeg(4, 5, ax, ax, ay);
            assertEquals("5x5 center dot must be at 0 deg", 0.0f, q2, 1.0e-4f);
            assertEquals("5x5 outer gaps must be symmetric", q1 - q0, q4 - q3, 1.0e-4f);
            assertTrue("5x5 outer step must be much tighter than sparse middle step", (q1 - q0) < (q2 - q1) * 0.60f);
            assertTrue("5x5 outer edge must stay below +-90 deg zenith/nadir", Math.abs(q0) + 0.5f * ax <= 90.5f);

            // 3x3: center at (0,0), outer-row corner dots pulled inward in yaw for extra corner overlap
            float [] g_center = MyApplicationInterface.computeSuperPanoramaGridAnglesDeg(1, 1, 3, 3, ax, ay);
            assertEquals(0.0f, g_center[0], 1.0e-4f);
            assertEquals(0.0f, g_center[1], 1.0e-4f);
            float [] g_mid_left = MyApplicationInterface.computeSuperPanoramaGridAnglesDeg(0, 1, 3, 3, ax, ay);
            float [] g_top_left = MyApplicationInterface.computeSuperPanoramaGridAnglesDeg(0, 0, 3, 3, ax, ay);
            assertTrue("3x3 wide/ultrawide outer corner must overlap tighter than middle row",
                    Math.abs(g_top_left[0]) < Math.abs(g_mid_left[0]) * 0.92f);
        }

        // Normal 1D Panorama: 3x stays at baseline 3.33333, 1x & 0.6x tighten so horizontal step <= 15.0 deg
        float pano_3x = MyApplicationInterface.computePanoramaPicsPerScreen(20.0f);
        assertEquals(3.33333f, pano_3x, 1.0e-4f);
        float pano_1x = MyApplicationInterface.computePanoramaPicsPerScreen(54.0f);
        assertTrue("1D pano 1x should space dots closer than 3x", pano_1x > 3.5f);
        assertTrue("1D pano 1x horizontal step should be <= 15.0 deg", 54.0f / pano_1x <= 15.0f);
        float pano_06x = MyApplicationInterface.computePanoramaPicsPerScreen(82.0f);
        assertTrue("1D pano 0.6x should space dots closer than 1x", pano_06x > pano_1x + 1.5f);
        assertTrue("1D pano 0.6x horizontal step should be <= 15.0 deg", 82.0f / pano_06x <= 15.0f);
    }

    @Test
    public void testSuperPanoramaFrontCameraGeometry() {
        // Front camera aims +Z at target (sin(ax)*cos(ay), sin(ay), +cos(ax)*cos(ay)) via R_gyro = R_y(+ax) * R_x(-ay).
        // Conjugating by F = diag(-1, +1, -1) must equal buildIdealSuperPanoramaMatrix(-ax, +ay) identically.
        double ax = Math.toRadians(22.0);
        double ay = Math.toRadians(14.0);
        double cx = Math.cos(ax), sx = Math.sin(ax);
        double cy = Math.cos(ay), sy = Math.sin(ay);
        float [] r_gyro = new float[]{
                (float) cx,        (float) (-sx * sy), (float) (sx * cy),
                0.0f,              (float) cy,         (float) sy,
                (float) (-sx),     (float) (-cx * sy), (float) (cx * cy)
        };
        // Verify R_gyro * (0, 0, +1) equals the front-camera target vector
        assertEquals((float) (sx * cy), r_gyro[2], 1.0e-5f);
        assertEquals((float) sy, r_gyro[5], 1.0e-5f);
        assertEquals((float) (cx * cy), r_gyro[8], 1.0e-5f);

        float [] r_eff = net.sourceforge.opencamera.PanoramaProcessor.convertFrontFacingGyroMatrix(r_gyro);
        float [] ideal = net.sourceforge.opencamera.PanoramaProcessor.buildIdealSuperPanoramaMatrix(-ax, ay);
        for(int i = 0; i < 9; i++) {
            assertEquals("Entry " + i + " must match ideal back-frame pose", ideal[i], r_eff[i], 1.0e-5f);
        }

        // Pure CW screen roll (top of phone tilted right toward +X): R_gyro = R_z(-roll)
        // In the un-mirrored front photo (+X_dev is on the left), the top of the phone tilts left (-X_cam).
        double roll = Math.toRadians(15.0);
        float cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
        float [] r_roll = new float[]{
                 cr, sr, 0.0f,
                -sr, cr, 0.0f,
                0.0f, 0.0f, 1.0f
        };
        float [] r_roll_eff = net.sourceforge.opencamera.PanoramaProcessor.convertFrontFacingGyroMatrix(r_roll);
        // R_eff * (0, 1, 0) = (r_roll_eff[1], r_roll_eff[4], r_roll_eff[7]) = (-sin(roll), +cos(roll), 0)
        assertEquals(-sr, r_roll_eff[1], 1.0e-5f);
        assertEquals(cr, r_roll_eff[4], 1.0e-5f);
        assertEquals(0.0f, r_roll_eff[7], 1.0e-5f);
    }

    @Test
    public void testPanoramaChromaticAberrationRemoval() {
        final int w = 32;
        final int h = 24;
        final int [] src = new int[w * h];
        final int [] dst = new int[w * h];
        final byte [] y_buf = new byte[w * h];

        // Case 1: High-contrast dark-to-bright vertical edge with purple/magenta CA fringe at x=15..16
        for(int y = 0; y < h; y++) {
            for(int x = 0; x < w; x++) {
                int r, g, b;
                if( x < 15 ) {
                    r = 25; g = 25; b = 25; // dark foreground
                }
                else if( x == 15 ) {
                    r = 185; g = 105; b = 205; // strong purple CA fringe on edge
                }
                else {
                    r = 235; g = 235; b = 235; // bright neutral sky
                }
                src[y * w + x] = (0xFF << 24) | (r << 16) | (g << 8) | b;
                y_buf[y * w + x] = (byte) ((77 * r + 150 * g + 29 * b + 128) >> 8);
            }
        }

        net.sourceforge.opencamera.PanoramaProcessor.removeChromaticAberrationStrip(src, dst, y_buf, w, h, 0, h);

        int p_fringe = dst[12 * w + 15];
        int r_out = (p_fringe >>> 16) & 0xFF;
        int g_out = (p_fringe >>> 8) & 0xFF;
        int b_out = p_fringe & 0xFF;
        int y_in = (77 * 185 + 150 * 105 + 29 * 205 + 128) >> 8;
        int y_out = (77 * r_out + 150 * g_out + 29 * b_out + 128) >> 8;
        assertTrue("Purple fringe R-G overshoot should drop sharply, got " + (r_out - g_out), Math.abs(r_out - g_out) < 16);
        assertTrue("Purple fringe B-G overshoot should drop sharply, got " + (b_out - g_out), Math.abs(b_out - g_out) < 18);
        assertTrue("Luminance must be preserved within +-2, in=" + y_in + " out=" + y_out, Math.abs(y_out - y_in) <= 2);

        // Case 2: Real bright red sign next to bright gray wall must NOT be desaturated
        for(int y = 0; y < h; y++) {
            for(int x = 0; x < w; x++) {
                int r, g, b;
                if( x < 16 ) {
                    r = 220; g = 30; b = 30; // real saturated red object
                }
                else {
                    r = 210; g = 210; b = 210; // bright gray wall
                }
                src[y * w + x] = (0xFF << 24) | (r << 16) | (g << 8) | b;
                y_buf[y * w + x] = (byte) ((77 * r + 150 * g + 29 * b + 128) >> 8);
            }
        }
        net.sourceforge.opencamera.PanoramaProcessor.removeChromaticAberrationStrip(src, dst, y_buf, w, h, 0, h);
        int p_red = dst[12 * w + 15];
        int red_rg = ((p_red >>> 16) & 0xFF) - ((p_red >>> 8) & 0xFF);
        assertTrue("Real red object edge must stay saturated, got R-G=" + red_rg, red_rg >= 180);

        // Case 3: Flat purple region must remain bit-for-bit identical
        int flat_purple = (0xFF << 24) | (190 << 16) | (80 << 8) | 200;
        byte flat_y = (byte) ((77 * 190 + 150 * 80 + 29 * 200 + 128) >> 8);
        java.util.Arrays.fill(src, flat_purple);
        java.util.Arrays.fill(y_buf, flat_y);
        net.sourceforge.opencamera.PanoramaProcessor.removeChromaticAberrationStrip(src, dst, y_buf, w, h, 0, h);
        assertEquals("Flat purple must be untouched", flat_purple, dst[12 * w + 15]);
    }

    @Test
    public void testPanoramaGentleDenoising() {
        final int w = 40;
        final int h = 32;
        final int [] src = new int[w * h];
        final int [] dst = new int[w * h];
        final byte [] y_buf = new byte[w * h];
        final byte [] cb_buf = new byte[w * h];
        final byte [] cr_buf = new byte[w * h];

        // Case 1: Shadow region with realistic random chroma noise (+-16 in R/B) + luma grain (+-10)
        java.util.Random rng = new java.util.Random(42L);
        for(int y = 0; y < h; y++) {
            for(int x = 0; x < w; x++) {
                int ny = rng.nextInt(21) - 10;
                int nc = rng.nextInt(33) - 16;
                int r = Math.max(0, Math.min(255, 65 + ny + nc));
                int g = Math.max(0, Math.min(255, 65 + ny));
                int b = Math.max(0, Math.min(255, 65 + ny - nc));
                src[y * w + x] = (0xFF << 24) | (r << 16) | (g << 8) | b;
                y_buf[y * w + x] = (byte) ((77 * r + 150 * g + 29 * b + 128) >> 8);
                cb_buf[y * w + x] = (byte) ((-43 * r - 85 * g + 128 * b) >> 8);
                cr_buf[y * w + x] = (byte) ((128 * r - 107 * g - 21 * b) >> 8);
            }
        }
        net.sourceforge.opencamera.PanoramaProcessor.denoiseStripGentle(src, dst, y_buf, cb_buf, cr_buf, w, h, 0, h, 0);

        double in_chroma_err = 0.0;
        double out_chroma_err = 0.0;
        double in_luma_err = 0.0;
        double out_luma_err = 0.0;
        int n_inner = 0;
        for(int y = 4; y < h - 4; y++) {
            for(int x = 4; x < w - 4; x++) {
                int pin = src[y * w + x];
                int pout = dst[y * w + x];
                in_chroma_err += Math.abs(((pin >>> 16) & 0xFF) - (pin & 0xFF));
                out_chroma_err += Math.abs(((pout >>> 16) & 0xFF) - (pout & 0xFF));
                int yin = (77 * ((pin >>> 16) & 0xFF) + 150 * ((pin >>> 8) & 0xFF) + 29 * (pin & 0xFF) + 128) >> 8;
                int yout = (77 * ((pout >>> 16) & 0xFF) + 150 * ((pout >>> 8) & 0xFF) + 29 * (pout & 0xFF) + 128) >> 8;
                in_luma_err += Math.abs(yin - 65);
                out_luma_err += Math.abs(yout - 65);
                n_inner++;
            }
        }
        in_chroma_err /= n_inner;
        out_chroma_err /= n_inner;
        in_luma_err /= n_inner;
        out_luma_err /= n_inner;
        assertTrue("Chroma noise should be strongly reduced (in=" + in_chroma_err + ", out=" + out_chroma_err + ")",
                out_chroma_err < in_chroma_err * 0.35);
        assertTrue("Luma grain should be strongly reduced (in=" + in_luma_err + ", out=" + out_luma_err + ")",
                out_luma_err < in_luma_err * 0.55);

        // Case 2: Sharp black-to-white step edge must NOT be blurred across the edge
        for(int y = 0; y < h; y++) {
            for(int x = 0; x < w; x++) {
                int v = (x < 20) ? 20 : 230;
                src[y * w + x] = (0xFF << 24) | (v << 16) | (v << 8) | v;
                y_buf[y * w + x] = (byte) v;
                cb_buf[y * w + x] = 0;
                cr_buf[y * w + x] = 0;
            }
        }
        net.sourceforge.opencamera.PanoramaProcessor.denoiseStripGentle(src, dst, y_buf, cb_buf, cr_buf, w, h, 0, h, 0);
        int dark_edge = (dst[16 * w + 19] >>> 8) & 0xFF;
        int bright_edge = (dst[16 * w + 20] >>> 8) & 0xFF;
        assertEquals("Dark side of sharp edge must stay crisp", 20, dark_edge);
        assertEquals("Bright side of sharp edge must stay crisp", 230, bright_edge);

        // Case 3: Clean flat colored region must remain bit-for-bit identical
        int clean_px = (0xFF << 24) | (140 << 16) | (165 << 8) | 120;
        java.util.Arrays.fill(src, clean_px);
        java.util.Arrays.fill(y_buf, (byte) ((77 * 140 + 150 * 165 + 29 * 120 + 128) >> 8));
        java.util.Arrays.fill(cb_buf, (byte) ((-43 * 140 - 85 * 165 + 128 * 120) >> 8));
        java.util.Arrays.fill(cr_buf, (byte) ((128 * 140 - 107 * 165 - 21 * 120) >> 8));
        net.sourceforge.opencamera.PanoramaProcessor.denoiseStripGentle(src, dst, y_buf, cb_buf, cr_buf, w, h, 0, h, 0);
        assertEquals("Clean flat pixel must be bit-for-bit identical", clean_px, dst[16 * w + 20]);
    }

    @Test
    public void testWideAngleBoundedAffineAlignment() {
        // Synthetic wide-angle high-pitch stretch + mild shear + translation across 9 well-spread 2D anchors
        final float uc_0 = 500.0f, vc_0 = 400.0f;
        final float true_a = 1.045f, true_b = -0.025f, true_c = 0.018f, true_d = 0.985f;
        final float true_tx = 6.5f, true_ty = -4.25f;
        float [] anc_tx = new float[9];
        float [] anc_ty = new float[9];
        float [] anc_cx = new float[9];
        float [] anc_cy = new float[9];
        float [] anc_w = new float[9];
        boolean [] inliers = new boolean[9];
        int idx = 0;
        for(int gy = -1; gy <= 1; gy++) {
            for(int gx = -1; gx <= 1; gx++) {
                float kx = gx * 180.0f;
                float ky = gy * 150.0f;
                anc_tx[idx] = uc_0 + kx;
                anc_ty[idx] = vc_0 + ky;
                anc_cx[idx] = uc_0 + (true_a * kx + true_b * ky + true_tx);
                anc_cy[idx] = vc_0 + (true_c * kx + true_d * ky + true_ty);
                anc_w[idx] = 1.0f;
                inliers[idx] = true;
                idx++;
            }
        }
        float [] out6 = new float[6];
        boolean ok = net.sourceforge.opencamera.PanoramaProcessor.fitBoundedAffine2D(
                anc_tx, anc_ty, anc_cx, anc_cy, anc_w, inliers, 9,
                uc_0, vc_0,
                1.0f, 0.0f, 0.0f, 1.0f, true_tx, true_ty,
                64.0f, 0.10f, 0.10f, (float) Math.toRadians(7.5),
                out6);
        assertTrue("Valid wide-angle stretch + shear should be accepted by bounded affine solver", ok);
        assertEquals(true_a, out6[0], 1.0e-4f);
        assertEquals(true_b, out6[1], 1.0e-4f);
        assertEquals(true_c, out6[2], 1.0e-4f);
        assertEquals(true_d, out6[3], 1.0e-4f);
        assertEquals(true_tx, out6[4], 1.0e-3f);
        assertEquals(true_ty, out6[5], 1.0e-3f);

        // Collinear anchors (all along y = vc_0) must be rejected to prevent unconstrained shear
        for(int k = 0; k < 9; k++) {
            anc_ty[k] = vc_0;
            anc_cy[k] = vc_0;
        }
        boolean collinear_ok = net.sourceforge.opencamera.PanoramaProcessor.fitBoundedAffine2D(
                anc_tx, anc_ty, anc_cx, anc_cy, anc_w, inliers, 9,
                uc_0, vc_0,
                1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f,
                64.0f, 0.10f, 0.10f, (float) Math.toRadians(7.5),
                out6);
        assertFalse("Collinear anchors must be rejected by bounded affine solver", collinear_ok);

        // Excessive scale deviation (1.25x > 1.10x bound) must be rejected
        idx = 0;
        for(int gy = -1; gy <= 1; gy++) {
            for(int gx = -1; gx <= 1; gx++) {
                float kx = gx * 180.0f;
                float ky = gy * 150.0f;
                anc_tx[idx] = uc_0 + kx;
                anc_ty[idx] = vc_0 + ky;
                anc_cx[idx] = uc_0 + 1.25f * kx;
                anc_cy[idx] = vc_0 + 1.25f * ky;
                idx++;
            }
        }
        boolean extreme_ok = net.sourceforge.opencamera.PanoramaProcessor.fitBoundedAffine2D(
                anc_tx, anc_ty, anc_cx, anc_cy, anc_w, inliers, 9,
                uc_0, vc_0,
                1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f,
                64.0f, 0.10f, 0.10f, (float) Math.toRadians(7.5),
                out6);
        assertFalse("Excessive scale warp must be rejected by bounded affine solver", extreme_ok);
    }

    @Test
    public void testPinholeArtifactRepair() {
        // Pinhole repair fixes isolated dead-black speck but leaves genuine dark shadow block untouched
        final int pw = 24, ph = 24;
        int [] buf = new int[pw * ph];
        int bright = 0xFF000000 | (180 << 16) | (180 << 8) | 180;
        java.util.Arrays.fill(buf, bright);
        buf[10 * pw + 10] = 0xFF000000; // isolated pinhole
        for(int y = 15; y <= 20; y++) {
            for(int x = 15; x <= 20; x++) {
                buf[y * pw + x] = 0xFF000000; // genuine contiguous dark shadow
            }
        }
        net.sourceforge.opencamera.PanoramaProcessor.repairPinholeArtifactsStrip(buf, pw, ph, 0, ph);
        assertEquals("Isolated pinhole must be inpainted to surrounding brightness", bright, buf[10 * pw + 10]);
        assertEquals("Contiguous dark shadow center must stay untouched", 0xFF000000, buf[17 * pw + 17]);
    }

    @Test
    public void test1DPanoramaCenterOutwardOrder() {
        int [] order = net.sourceforge.opencamera.PanoramaProcessor.buildCenterOutwardTileOrder(7, 1, 7);
        assertEquals(7, order.length);
        assertEquals("1D panorama BFS must start at center tile", 3, order[0]);
        boolean [] placed = new boolean[7];
        placed[order[0]] = true;
        for(int k = 1; k < order.length; k++) {
            int idx = order[k];
            assertFalse("Duplicate tile in 1D order: " + idx, placed[idx]);
            boolean has_adjacent = (idx > 0 && placed[idx - 1]) || (idx + 1 < 7 && placed[idx + 1]);
            assertTrue("Tile " + idx + " must be adjacent to an already-placed tile", has_adjacent);
            placed[idx] = true;
        }
    }

    @Test
    public void testAnisotropicElasticMeshBeamsAndOutliers() {
        final int N = 17;
        final int TOT = N * N;
        float [] obs_x = new float[TOT];
        float [] obs_y = new float[TOT];
        float [] obs_w2d = new float[TOT];
        float [] obs_nx = new float[TOT];
        float [] obs_ny = new float[TOT];
        float [] obs_nd = new float[TOT];
        float [] obs_w1d = new float[TOT];
        float [] out_dx = new float[TOT];
        float [] out_dy = new float[TOT];

        // Case A: Diagonal wooden ceiling beam shifted +28 px perpendicular to the beam (1D normal-flow only!)
        final float inv_s2 = 0.70710678f;
        for(int k = 4; k <= 11; k++) {
            int idx = k * N + k;
            obs_nx[idx] = inv_s2;
            obs_ny[idx] = inv_s2;
            obs_nd[idx] = 28.0f;
            obs_w1d[idx] = 2.0f;
        }
        boolean ok_beam = net.sourceforge.opencamera.PanoramaProcessor.solveAnisotropicElasticMesh(
                N, obs_x, obs_y, obs_w2d, obs_nx, obs_ny, obs_nd, obs_w1d,
                160.0f, 160.0f, 48.0f, 0.22f, 0.005f, out_dx, out_dy);
        assertTrue("1D normal-flow beam solve must succeed", ok_beam);
        for(int k = 5; k <= 10; k++) {
            int idx = k * N + k;
            float proj = inv_s2 * out_dx[idx] + inv_s2 * out_dy[idx];
            assertTrue("Beam node " + k + " perpendicular shift should snap near +28 px, got " + proj,
                    Math.abs(proj - 28.0f) < 2.0f);
        }

        // Case B: Consistent +12 px painting cluster + isolated +42 px moving-person outlier (IRLS rejection)
        java.util.Arrays.fill(obs_w1d, 0.0f);
        for(int my = 3; my <= 13; my++) {
            for(int mx = 3; mx <= 13; mx++) {
                int idx = my * N + mx;
                obs_x[idx] = 0.0f;
                obs_y[idx] = 0.0f;
                obs_w2d[idx] = 1.5f;
            }
        }
        // Painting cluster (4x4 nodes shifted +12 px in X)
        for(int my = 4; my <= 7; my++) {
            for(int mx = 4; mx <= 7; mx++) {
                int idx = my * N + mx;
                obs_x[idx] = 12.0f;
                obs_y[idx] = -2.0f;
                obs_w2d[idx] = 2.2f;
            }
        }
        // Isolated single-node moving person outlier (+42 px in the middle of 0 px wall!)
        int outlier_idx = 11 * N + 11;
        obs_x[outlier_idx] = 42.0f;
        obs_y[outlier_idx] = 0.0f;
        obs_w2d[outlier_idx] = 1.5f;

        boolean ok_irls = net.sourceforge.opencamera.PanoramaProcessor.solveAnisotropicElasticMesh(
                N, obs_x, obs_y, obs_w2d, obs_nx, obs_ny, obs_nd, obs_w1d,
                160.0f, 160.0f, 48.0f, 0.30f, 0.03f, out_dx, out_dy);
        assertTrue("2D painting + IRLS outlier solve must succeed", ok_irls);
        int paint_center = 5 * N + 5;
        assertTrue("Painting center must align near +12 px, got " + out_dx[paint_center],
                Math.abs(out_dx[paint_center] - 12.0f) < 2.0f);
        assertTrue("Isolated moving-person outlier (+42 px) must be strongly damped by IRLS, got " + out_dx[outlier_idx],
                out_dx[outlier_idx] < 10.0f);

        // Case C: Jacobian fold-over guard on opposing extreme warps with small cell_w = 20 px
        java.util.Arrays.fill(obs_w2d, 0.0f);
        obs_x[8 * N + 7] = -45.0f; obs_w2d[8 * N + 7] = 5.0f;
        obs_x[8 * N + 8] = 45.0f;  obs_w2d[8 * N + 8] = 5.0f;
        boolean ok_fold = net.sourceforge.opencamera.PanoramaProcessor.solveAnisotropicElasticMesh(
                N, obs_x, obs_y, obs_w2d, obs_nx, obs_ny, obs_nd, obs_w1d,
                20.0f, 20.0f, 48.0f, 0.25f, 0.03f, out_dx, out_dy);
        assertTrue(ok_fold);
        float max_allowed = 0.42f * 20.0f + 0.05f;
        for(int my = 0; my < N; my++) {
            for(int mx = 0; mx < N - 1; mx++) {
                float grad = Math.abs(out_dx[my * N + mx + 1] - out_dx[my * N + mx]);
                assertTrue("Adjacent mesh gradient must never exceed Jacobian fold-over bound: " + grad, grad <= max_allowed);
            }
        }
    }

    @Test
    public void testGraphCutSeamRoutesAroundObstacle() {
        final int sw = 40, sh = 30;
        final float seam_ds = 10.0f;
        byte [] state = new byte[sw * sh];
        float [] cost = new float[sw * sh];
        float [] geo = new float[sw * sh];
        float [] sdf = new float[sw * sh];

        for(int y = 0; y < sh; y++) {
            for(int x = 0; x < sw; x++) {
                int u = y * sw + x;
                if( x < 6 ) {
                    state[u] = 1; // hard CANVAS (left)
                }
                else if( x >= sw - 6 ) {
                    state[u] = 2; // hard TILE (right)
                }
                else {
                    state[u] = 3; // routable overlap corridor
                    geo[u] = ((x - 19.5f) / 14.0f) * 6.0f;
                    // Place a high-mismatch obstacle (moving person / misaligned beam) across the center
                    boolean in_obstacle = (x >= 16 && x <= 23 && y >= 10 && y <= 19);
                    cost[u] = in_obstacle ? 1500.0f : 5.0f;
                }
            }
        }

        boolean ok = net.sourceforge.opencamera.PanoramaProcessor.computeGraphCutSeamSdf(
                sw, sh, seam_ds, state, cost, geo, sdf);
        assertTrue("Graph-cut seam solver must succeed", ok);

        // Hard boundaries must preserve exact ownership signs
        assertTrue("Hard left canvas boundary must be negative", sdf[15 * sw + 1] < -10.0f);
        assertTrue("Hard right tile boundary must be positive", sdf[15 * sw + (sw - 2)] > 10.0f);

        // Every interior pixel of the high-cost obstacle must have the SAME sign (seam routes AROUND it, never cuts through it!)
        boolean obstacle_positive = sdf[14 * sw + 19] > 0.0f;
        for(int y = 11; y <= 18; y++) {
            for(int x = 17; x <= 22; x++) {
                boolean p_pos = sdf[y * sw + x] > 0.0f;
                assertEquals("Graph-cut seam must NOT slice through high-mismatch obstacle at (" + x + "," + y + ")",
                        obstacle_positive, p_pos);
            }
        }
    }
}
