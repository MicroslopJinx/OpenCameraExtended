package net.sourceforge.opencamera;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/** Handles gyro sensor.
 */
public class GyroSensor implements SensorEventListener {
    private static final String TAG = "GyroSensor";

    final private SensorManager mSensorManager;
    final private Sensor mSensor;
    final private Sensor mSensorAccel;

    private boolean is_recording;
    private boolean is_front_facing;
    private long timestamp;

    private static final float NS2S = 1.0f / 1000000000.0f;
    private final float [] deltaRotationVector = new float[4];
    private boolean has_gyroVector;
    private final float [] gyroVector = new float[3];
    private final float [] currentRotationMatrix = new float[9];
    private final float [] currentRotationMatrixGyroOnly = new float[9];
    private final float [] deltaRotationMatrix = new float[9];
    private final float [] tempMatrix = new float[9];
    private final float [] temp2Matrix = new float[9];

    private boolean has_init_accel = false;
    private final float [] initAccelVector = new float[3];
    private final float [] accelVector = new float[3];

    private boolean has_original_rotation_matrix;
    private final float [] originalRotationMatrix = new float[9];
    private boolean has_rotationVector;
    private final float [] rotationVector = new float[3];

    // temporary vectors:
    private final float [] tempVector = new float[3];
    private final float [] inVector = new float[3];

    public interface TargetCallback {
        /** Called when the target has been achieved.
         * @param indx Index of the target that has been achieved.
         */
        void onAchieved(int indx);
        /* Called when the orientation is significantly far from the target.
         */
        void onTooFar();
    }

    private boolean hasTarget;
    //private final float [] targetVector = new float[3];
    private final List<float []> targetVectors = new ArrayList<>();
    private float targetAngle; // target angle in radians
    private float uprightAngleTol; // in radians
    private boolean targetAchieved;
    private float tooFarAngle; // in radians
    private TargetCallback targetCallback;
    private boolean has_lastTargetAngle;
    private float lastTargetAngle;
    private int lastTargetIndx = -1;
    private long inTargetSinceMs;
    private int is_upright; // if hasTarget==true, this stores whether the "upright" orientation of the device is close enough to the orientation when recording was started: 0 for yes, otherwise -1 for too anti-clockwise, +1 for too clockwise

    GyroSensor(Context context) {
        mSensorManager = (SensorManager)context.getSystemService(Context.SENSOR_SERVICE);

        mSensor = mSensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        mSensorAccel = mSensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);

        //mSensor = mSensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        //mSensor = mSensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        //mSensorAccel = null;

        if( MyDebug.LOG ) {
            Log.d(TAG, "GyroSensor");
            if( mSensor == null )
                Log.d(TAG, "gyroscope not available");
            else if( mSensorAccel == null )
                Log.d(TAG, "accelerometer not available");
        }
        setToIdentity();
    }

    boolean hasSensors() {
        // even though the gyro sensor works if mSensorAccel is not present, for best behaviour we require them both
        return mSensor != null && mSensorAccel != null;
    }

    private void setToIdentity() {
        for(int i=0;i<9;i++) {
            currentRotationMatrix[i] = 0.0f;
        }
        currentRotationMatrix[0] = 1.0f;
        currentRotationMatrix[4] = 1.0f;
        currentRotationMatrix[8] = 1.0f;
        System.arraycopy(currentRotationMatrix, 0, currentRotationMatrixGyroOnly, 0, 9);

        for(int i=0;i<3;i++) {
            initAccelVector[i] = 0.0f;
            // don't set accelVector, rotationVector, gyroVector to 0 here, as we continually smooth the values even when not recording
        }
        has_init_accel = false;
        has_original_rotation_matrix = false;
    }

    /** Helper method to set a 3D vector.
     */
    static void setVector(final float[] vector, float x, float y, float z) {
        vector[0] = x;
        vector[1] = y;
        vector[2] = z;
    }

    /** Helper method to access the (i, j)th component of a 3x3 matrix.
     */
    private static float getMatrixComponent(final float [] matrix, int row, int col) {
        return matrix[row*3+col];
    }

    /** Helper method to set the (i, j)th component of a 3x3 matrix.
     */
    private static void setMatrixComponent(final float [] matrix, int row, int col, float value) {
        matrix[row*3+col] = value;
    }

    /** Helper method to multiply 3x3 matrix with a 3D vector.
     */
    public static void transformVector(final float [] result, final float [] matrix, final float [] vector) {
        // result[i] = matrix[ij] . vector[j]
        for(int i=0;i<3;i++) {
            result[i] = 0.0f;
            for(int j=0;j<3;j++) {
                result[i] += getMatrixComponent(matrix, i, j) * vector[j];
            }
        }
    }

    /** Helper method to multiply the transpose of a 3x3 matrix with a 3D vector.
     *  For 3x3 rotation (orthonormal) matrices, the transpose is the inverse.
     */
    private void transformTransposeVector(final float [] result, final float [] matrix, final float [] vector) {
        // result[i] = matrix[ji] . vector[j]
        for(int i=0;i<3;i++) {
            result[i] = 0.0f;
            for(int j=0;j<3;j++) {
                result[i] += getMatrixComponent(matrix, j, i) * vector[j];
            }
        }
    }

    /* We should enable sensors before startRecording(), so that we can apply smoothing to the
     * sensors to reduce noise.
     * This should be limited to when we might want to use the gyro, to help battery life.
     */
    void enableSensors() {
        if( MyDebug.LOG )
            Log.d(TAG, "enableSensors");
        has_rotationVector = false;
        has_gyroVector = false;
        for(int i=0;i<3;i++) {
            accelVector[i] = 0.0f;
            rotationVector[i] = 0.0f;
            gyroVector[i] = 0.0f;
        }

        if( mSensor != null )
            mSensorManager.registerListener(this, mSensor, SensorManager.SENSOR_DELAY_GAME);
        if( mSensorAccel != null )
            mSensorManager.registerListener(this, mSensorAccel, SensorManager.SENSOR_DELAY_GAME);
    }

    void disableSensors() {
        if( MyDebug.LOG )
            Log.d(TAG, "disableSensors");
        mSensorManager.unregisterListener(this);
    }

    void startRecording() {
        if( MyDebug.LOG )
            Log.d(TAG, "startRecording");
        is_recording = true;
        timestamp = 0;
        setToIdentity();
    }

    void stopRecording() {
        if( is_recording ) {
            if( MyDebug.LOG )
                Log.d(TAG, "stopRecording");
            is_recording = false;
            timestamp = 0;
        }
    }

    void setFrontFacing(boolean is_front_facing) {
        this.is_front_facing = is_front_facing;
    }

    public boolean isFrontFacing() {
        return this.is_front_facing;
    }

    public boolean isRecording() {
        return this.is_recording;
    }

    void setTarget(float target_x, float target_y, float target_z, float targetAngle, float uprightAngleTol, float tooFarAngle, TargetCallback targetCallback) {
        this.hasTarget = true;
        this.targetAchieved = false;
        this.targetVectors.clear();
        addTarget(target_x, target_y, target_z);
        this.targetAngle = targetAngle;
        this.uprightAngleTol = uprightAngleTol;
        this.tooFarAngle = tooFarAngle;
        this.targetCallback = targetCallback;
        this.has_lastTargetAngle = false;
        this.lastTargetAngle = 0.0f;
        this.lastTargetIndx = -1;
        this.inTargetSinceMs = 0L;
    }

    void addTarget(float target_x, float target_y, float target_z) {
        float [] vector = new float[]{target_x, target_y, target_z};
        this.targetVectors.add(vector);
    }

    void clearTarget() {
        this.hasTarget = false;
        this.targetAchieved = false;
        this.targetVectors.clear();
        this.targetCallback = null;
        this.has_lastTargetAngle = false;
        this.lastTargetAngle = 0.0f;
        this.lastTargetIndx = -1;
        this.inTargetSinceMs = 0L;
    }

    void disableTargetCallback() {
        this.targetCallback = null;
    }

    boolean hasTarget() {
        return this.hasTarget;
    }

    boolean isTargetAchieved() {
        return this.hasTarget && this.targetAchieved;
    }

    public int isUpright() {
        return this.is_upright;
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private void adjustGyroForAccel() {
        if( timestamp == 0 ) {
            // don't have a gyro matrix yet
            return;
        }
        else if( !has_init_accel ) {
            return;
        }
        /*if( true )
            return;*/ // don't use accelerometer for now

        //transformVector(tempVector, currentRotationMatrix, initAccelVector);
        // tempVector is now the initAccelVector transformed by the gyro matrix
        //transformTransposeVector(tempVector, currentRotationMatrix, initAccelVector);
        transformVector(tempVector, currentRotationMatrix, accelVector);
        // tempVector is now the accelVector transformed by the gyro matrix
        double cos_angle = (tempVector[0] * initAccelVector[0] + tempVector[1] * initAccelVector[1] + tempVector[2] * initAccelVector[2]);
        /*if( MyDebug.LOG ) {
            Log.d(TAG, "adjustGyroForAccel:");
            Log.d(TAG, "### currentRotationMatrix row 0: " + currentRotationMatrix[0] + " , " + currentRotationMatrix[1] + " , " + currentRotationMatrix[2]);
            Log.d(TAG, "### currentRotationMatrix row 1: " + currentRotationMatrix[3] + " , " + currentRotationMatrix[4] + " , " + currentRotationMatrix[5]);
            Log.d(TAG, "### currentRotationMatrix row 2: " + currentRotationMatrix[6] + " , " + currentRotationMatrix[7] + " , " + currentRotationMatrix[8]);
            Log.d(TAG, "### initAccelVector: " + initAccelVector[0] + " , " + initAccelVector[1] + " , " + initAccelVector[2]);
            Log.d(TAG, "### accelVector: " + accelVector[0] + " , " + accelVector[1] + " , " + accelVector[2]);
            Log.d(TAG, "### tempVector: " + tempVector[0] + " , " + tempVector[1] + " , " + tempVector[2]);
            Log.d(TAG, "### cos_angle: " + cos_angle);
        }*/
        if( cos_angle >= 0.99999999995 ) {
            // gyroscope already matches accelerometer
            return;
        }

        double angle = Math.acos(cos_angle);
        angle *= 0.02f; // filter
        cos_angle = Math.cos(angle);

        /*
        // compute matrix to transform tempVector to accelVector
        // compute (tempVector X accelVector) normalised
        double a_x = tempVector[1] * accelVector[2] - tempVector[2] * accelVector[1];
        double a_y = tempVector[2] * accelVector[0] - tempVector[0] * accelVector[2];
        double a_z = tempVector[0] * accelVector[1] - tempVector[1] * accelVector[0];
        */
        // compute matrix to transform tempVector to initAccelVector
        // compute (tempVector X initAccelVector) normalised
        double a_x = tempVector[1] * initAccelVector[2] - tempVector[2] * initAccelVector[1];
        double a_y = tempVector[2] * initAccelVector[0] - tempVector[0] * initAccelVector[2];
        double a_z = tempVector[0] * initAccelVector[1] - tempVector[1] * initAccelVector[0];
        double a_mag = Math.sqrt(a_x*a_x + a_y*a_y + a_z*a_z);
        if( a_mag < 1.0e-5 ) {
            // parallel or anti-parallel case
            return;
        }
        a_x /= a_mag;
        a_y /= a_mag;
        a_z /= a_mag;
        double sin_angle = Math.sqrt(1.0-cos_angle*cos_angle);
        // from http://immersivemath.com/forum/question/rotation-matrix-from-one-vector-to-another/
        setMatrixComponent(tempMatrix, 0, 0, (float)(a_x*a_x*(1.0-cos_angle)+cos_angle));
        setMatrixComponent(tempMatrix, 0, 1, (float)(a_x*a_y*(1.0-cos_angle)-sin_angle*a_z));
        setMatrixComponent(tempMatrix, 0, 2, (float)(a_x*a_z*(1.0-cos_angle)+sin_angle*a_y));
        setMatrixComponent(tempMatrix, 1, 0, (float)(a_x*a_y*(1.0-cos_angle)+sin_angle*a_z));
        setMatrixComponent(tempMatrix, 1, 1, (float)(a_y*a_y*(1.0-cos_angle)+cos_angle));
        setMatrixComponent(tempMatrix, 1, 2, (float)(a_y*a_z*(1.0-cos_angle)-sin_angle*a_x));
        setMatrixComponent(tempMatrix, 2, 0, (float)(a_x*a_z*(1.0-cos_angle)-sin_angle*a_y));
        setMatrixComponent(tempMatrix, 2, 1, (float)(a_y*a_z*(1.0-cos_angle)+sin_angle*a_x));
        setMatrixComponent(tempMatrix, 2, 2, (float)(a_z*a_z*(1.0-cos_angle)+cos_angle));
        /*if( MyDebug.LOG ) {
            // test:
            System.arraycopy(tempVector, 0, inVector, 0, 3);
            transformVector(tempVector, tempMatrix, inVector);
            Log.d(TAG, "### tempMatrix row 0: " + tempMatrix[0] + " , " + tempMatrix[1] + " , " + tempMatrix[2]);
            Log.d(TAG, "### tempMatrix row 1: " + tempMatrix[3] + " , " + tempMatrix[4] + " , " + tempMatrix[5]);
            Log.d(TAG, "### tempMatrix row 2: " + tempMatrix[6] + " , " + tempMatrix[7] + " , " + tempMatrix[8]);
            Log.d(TAG, "### rotated tempVector: " + tempVector[0] + " , " + tempVector[1] + " , " + tempVector[2]);
        }*/
        // replace currentRotationMatrix with tempMatrix.currentRotationMatrix
        // since [tempMatrix.currentRotationMatrix].[initAccelVector] = tempMatrix.tempVector = accelVector
        // since [tempMatrix.currentRotationMatrix].[accelVector] = tempMatrix.tempVector = initAccelVector
        for(int i=0;i<3;i++) {
            for(int j=0;j<3;j++) {
                float value = 0.0f;
                // temp2Matrix[ij] = tempMatrix[ik] * currentRotationMatrix[kj]
                for(int k=0;k<3;k++) {
                    value += getMatrixComponent(tempMatrix, i, k) * getMatrixComponent(currentRotationMatrix, k, j);
                }
                setMatrixComponent(temp2Matrix, i, j, value);
            }
        }

        System.arraycopy(temp2Matrix, 0, currentRotationMatrix, 0, 9);

        /*if( MyDebug.LOG ) {
            // test:
            //transformVector(tempVector, temp2Matrix, initAccelVector);
            //transformTransposeVector(tempVector, currentRotationMatrix, initAccelVector);
            transformVector(tempVector, temp2Matrix, accelVector);
            Log.d(TAG, "### new currentRotationMatrix row 0: " + temp2Matrix[0] + " , " + temp2Matrix[1] + " , " + temp2Matrix[2]);
            Log.d(TAG, "### new currentRotationMatrix row 1: " + temp2Matrix[3] + " , " + temp2Matrix[4] + " , " + temp2Matrix[5]);
            Log.d(TAG, "### new currentRotationMatrix row 2: " + temp2Matrix[6] + " , " + temp2Matrix[7] + " , " + temp2Matrix[8]);
            Log.d(TAG, "### new tempVector: " + tempVector[0] + " , " + tempVector[1] + " , " + tempVector[2]);
        }*/
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        /*if( MyDebug.LOG )
            Log.d(TAG, "onSensorChanged: " + event);*/
        if( event.sensor.getType() == Sensor.TYPE_ACCELEROMETER ) {
            final float sensor_alpha = 0.8f; // for filter
            for(int i=0;i<3;i++) {
                //this.accelVector[i] = event.values[i];
                this.accelVector[i] = sensor_alpha * this.accelVector[i] + (1.0f-sensor_alpha) * event.values[i];
            }

            double mag = Math.sqrt(accelVector[0]*accelVector[0] + accelVector[1]*accelVector[1] + accelVector[2]*accelVector[2]);
            if( mag > 1.0e-8 ) {
                //noinspection lossy-conversions
                accelVector[0] /= mag;
                //noinspection lossy-conversions
                accelVector[1] /= mag;
                //noinspection lossy-conversions
                accelVector[2] /= mag;
            }

            if( !has_init_accel ) {
                System.arraycopy(accelVector, 0, initAccelVector, 0, 3);
                has_init_accel = true;
            }

            adjustGyroForAccel();
        }
        else if( event.sensor.getType() == Sensor.TYPE_GYROSCOPE ) {
            if( has_gyroVector ) {
                final float sensor_alpha = 0.5f; // for filter
                for(int i=0;i<3;i++) {
                    //this.gyroVector[i] = event.values[i];
                    this.gyroVector[i] = sensor_alpha * this.gyroVector[i] + (1.0f-sensor_alpha) * event.values[i];
                }
            }
            else {
                System.arraycopy(event.values, 0, this.gyroVector, 0, 3);
                has_gyroVector = true;
            }

            // This timestep's delta rotation to be multiplied by the current rotation
            // after computing it from the gyro sample data.
            if( timestamp != 0 ) {
                final float dT = (event.timestamp - timestamp) * NS2S;
                // Axis of the rotation sample, not normalized yet.
                float axisX = gyroVector[0];
                float axisY = gyroVector[1];
                float axisZ = gyroVector[2];

                // Calculate the angular speed of the sample
                double omegaMagnitude = Math.sqrt(axisX*axisX + axisY*axisY + axisZ*axisZ);

                // Normalize the rotation vector if it's big enough to get the axis
                // (that is, EPSILON should represent your maximum allowable margin of error)
                if( omegaMagnitude > 1.0e-5 ) {
                    //noinspection lossy-conversions
                    axisX /= omegaMagnitude;
                    //noinspection lossy-conversions
                    axisY /= omegaMagnitude;
                    //noinspection lossy-conversions
                    axisZ /= omegaMagnitude;
                }

                // Integrate around this axis with the angular speed by the timestep
                // in order to get a delta rotation from this sample over the timestep
                // We will convert this axis-angle representation of the delta rotation
                // into a quaternion before turning it into the rotation matrix.
                double thetaOverTwo = omegaMagnitude * dT / 2.0f;
                float sinThetaOverTwo = (float)Math.sin(thetaOverTwo);
                float cosThetaOverTwo = (float)Math.cos(thetaOverTwo);
                deltaRotationVector[0] = sinThetaOverTwo * axisX;
                deltaRotationVector[1] = sinThetaOverTwo * axisY;
                deltaRotationVector[2] = sinThetaOverTwo * axisZ;
                deltaRotationVector[3] = cosThetaOverTwo;
                /*if( MyDebug.LOG ) {
                    Log.d(TAG, "### values: " + event.values[0] + " , " + event.values[1] + " , " + event.values[2]);
                    Log.d(TAG, "smoothed values: " + gyroVector[0] + " , " + gyroVector[1] + " , " + gyroVector[2]);
                }*/

                SensorManager.getRotationMatrixFromVector(deltaRotationMatrix, deltaRotationVector);
                // User code should concatenate the delta rotation we computed with the current rotation
                // in order to get the updated rotation.
                // currentRotationMatrix = currentRotationMatrix * deltaRotationMatrix;
                for(int i=0;i<3;i++) {
                    for(int j=0;j<3;j++) {
                        float value = 0.0f;
                        // tempMatrix[ij] = currentRotationMatrix[ik] * deltaRotationMatrix[kj]
                        for(int k=0;k<3;k++) {
                            value += getMatrixComponent(currentRotationMatrix, i, k) * getMatrixComponent(deltaRotationMatrix, k, j);
                        }
                        setMatrixComponent(tempMatrix, i, j, value);
                    }
                }

                System.arraycopy(tempMatrix, 0, currentRotationMatrix, 0, 9);

                for(int i=0;i<3;i++) {
                    for(int j=0;j<3;j++) {
                        float value = 0.0f;
                        // tempMatrix[ij] = currentRotationMatrixGyroOnly[ik] * deltaRotationMatrix[kj]
                        for(int k=0;k<3;k++) {
                            value += getMatrixComponent(currentRotationMatrixGyroOnly, i, k) * getMatrixComponent(deltaRotationMatrix, k, j);
                        }
                        setMatrixComponent(tempMatrix, i, j, value);
                    }
                }
                System.arraycopy(tempMatrix, 0, currentRotationMatrixGyroOnly, 0, 9);


                /*if( MyDebug.LOG ) {
                    setVector(inVector, 0.0f, 0.0f, -1.0f); // vector pointing behind the device's screen
                    transformVector(tempVector, currentRotationMatrix, inVector);
                    //transformTransposeVector(tempVector, currentRotationMatrix, inVector);
                    Log.d(TAG, "### gyro vector: " + tempVector[0] + " , " + tempVector[1] + " , " + tempVector[2]);
                }*/

                adjustGyroForAccel();

            }

            timestamp = event.timestamp;
        }
        else if( event.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR || event.sensor.getType() == Sensor.TYPE_GAME_ROTATION_VECTOR ) {
            if( has_rotationVector ) {
                //final float sensor_alpha = 0.7f; // for filter
                final float sensor_alpha = 0.8f; // for filter
                for(int i=0;i<3;i++) {
                    //this.rotationVector[i] = event.values[i];
                    this.rotationVector[i] = sensor_alpha * this.rotationVector[i] + (1.0f-sensor_alpha) * event.values[i];
                }
            }
            else {
                System.arraycopy(event.values, 0, this.rotationVector, 0, 3);
                has_rotationVector = true;
            }

            SensorManager.getRotationMatrixFromVector(tempMatrix, rotationVector);

            if( !has_original_rotation_matrix ) {
                System.arraycopy(tempMatrix, 0, originalRotationMatrix, 0, 9);
                has_original_rotation_matrix = event.values[3] != 1.0;
            }

            // current = originalT.new
            for(int i=0;i<3;i++) {
                for(int j=0;j<3;j++) {
                    float value = 0.0f;
                    // currentRotationMatrix[ij] = originalRotationMatrix[ki] * tempMatrix[kj]
                    for(int k=0;k<3;k++) {
                        value += getMatrixComponent(originalRotationMatrix, k, i) * getMatrixComponent(tempMatrix, k, j);
                    }
                    setMatrixComponent(currentRotationMatrix, i, j, value);
                }
            }

            if( MyDebug.LOG ) {
                Log.d(TAG, "### values: " + event.values[0] + " , " + event.values[1] + " , " + event.values[2] + " , " + event.values[3]);
                Log.d(TAG, "    " + currentRotationMatrix[0] + " , " + currentRotationMatrix[1] + " , " + currentRotationMatrix[2]);
                Log.d(TAG, "    " + currentRotationMatrix[3] + " , " + currentRotationMatrix[4] + " , " + currentRotationMatrix[5]);
                Log.d(TAG, "    " + currentRotationMatrix[6] + " , " + currentRotationMatrix[7] + " , " + currentRotationMatrix[8]);
            }
        }

        if( hasTarget ) {
            int n_too_far = 0;
            targetAchieved = false;
            for(int indx=0;indx<targetVectors.size();indx++) {
                float [] targetVector = targetVectors.get(indx);
                // first check if we are still "upright"
                setVector(inVector, 0.0f, 1.0f, 0.0f); // vector pointing in "up" direction
                transformVector(tempVector, currentRotationMatrix, inVector);
                /*if( MyDebug.LOG ) {
                    Log.d(TAG, "### transformed vector up: " + tempVector[0] + " , " + tempVector[1] + " , " + tempVector[2]);
                }*/
                /*float sin_angle_up = tempVector[0];
                if( Math.abs(sin_angle_up) <= 0.017452406437f ) {  // 1 degree
                    is_upright = 0;
                }
                else
                    is_upright = (sin_angle_up > 0) ? 1 : -1;*/
                // store up vector
                is_upright = 0;

                float ux = tempVector[0];
                float uy = tempVector[1];
                float uz = tempVector[2];

                // calculate target's expected up vector in world space, projected into plane perpendicular to targetVector:
                float ref_p_ux = - targetVector[0] * targetVector[1];
                float ref_p_uy = 1.0f - targetVector[1] * targetVector[1];
                float ref_p_uz = - targetVector[2] * targetVector[1];
                double ref_p_u_mag = Math.sqrt(ref_p_ux * ref_p_ux + ref_p_uy * ref_p_uy + ref_p_uz * ref_p_uz);

                if( ref_p_u_mag > 1.0e-5 ) {
                    //noinspection lossy-conversions
                    ref_p_ux /= ref_p_u_mag;
                    //noinspection lossy-conversions
                    ref_p_uy /= ref_p_u_mag;
                    //noinspection lossy-conversions
                    ref_p_uz /= ref_p_u_mag;

                    // camera's actual up vector projected into plane perpendicular to targetVector:
                    float u_dot_t = ux * targetVector[0] + uy * targetVector[1] + uz * targetVector[2];
                    float c_p_ux = ux - u_dot_t * targetVector[0];
                    float c_p_uy = uy - u_dot_t * targetVector[1];
                    float c_p_uz = uz - u_dot_t * targetVector[2];
                    double c_p_u_mag = Math.sqrt(c_p_ux * c_p_ux + c_p_uy * c_p_uy + c_p_uz * c_p_uz);

                    if( c_p_u_mag > 1.0e-5 ) {
                        //noinspection lossy-conversions
                        c_p_ux /= c_p_u_mag;
                        //noinspection lossy-conversions
                        c_p_uy /= c_p_u_mag;
                        //noinspection lossy-conversions
                        c_p_uz /= c_p_u_mag;

                        // cross product of camera's projected up vector and reference expected up vector:
                        float cross_x = c_p_uy * ref_p_uz - c_p_uz * ref_p_uy;
                        float cross_y = c_p_uz * ref_p_ux - c_p_ux * ref_p_uz;
                        float cross_z = c_p_ux * ref_p_uy - c_p_uy * ref_p_ux;

                        float sin_roll = (float) Math.sqrt(cross_x * cross_x + cross_y * cross_y + cross_z * cross_z);
                        float roll_angle = (float) Math.asin(Math.min(1.0f, sin_roll));

                        float effectiveUprightTol = (targetCallback == null) ? (this.uprightAngleTol * 2.0f) : this.uprightAngleTol;
                        if( roll_angle > effectiveUprightTol ) {
                            float dot = cross_x * targetVector[0] + cross_y * targetVector[1] + cross_z * targetVector[2];
                            is_upright = (is_front_facing ? (dot > 0) : (dot < 0)) ? 1 : -1;
                        }
                    }
                }

                // Always compute forward camera vector (-Z out back camera, +Z out front camera)
                setVector(inVector, 0.0f, 0.0f, is_front_facing ? 1.0f : -1.0f);
                transformVector(tempVector, currentRotationMatrix, inVector);

                float cos_angle = tempVector[0] * targetVector[0] + tempVector[1] * targetVector[1] + tempVector[2] * targetVector[2];
                cos_angle = Math.max(-1.0f, Math.min(1.0f, cos_angle));
                float angle = (float)Math.acos(cos_angle);

                if( targetCallback == null ) {
                    // Capture is already in flight after onAchieved(): use hysteresis tolerance so normal hand tremor
                    // during Camera2 shutter latency doesn't reject the photo and trap the user on the same target circle.
                    float inFlightAcceptAngle = Math.max(this.targetAngle * 3.0f, (float)Math.toRadians(4.5));
                    if( is_upright == 0 && angle <= inFlightAcceptAngle ) {
                        targetAchieved = true;
                    }
                }
                else if( is_upright == 0 ) {
                    long now_ms = (event.timestamp > 0) ? (event.timestamp / 1000000L) : (System.nanoTime() / 1000000L);
                    if( angle <= targetAngle ) {
                        if( MyDebug.LOG )
                            Log.d(TAG, "    ### achieved target angle: " + Math.toDegrees(angle) + " degrees");
                        targetAchieved = true;

                        boolean same_target = has_lastTargetAngle && (lastTargetIndx == indx);
                        if( !same_target ) {
                            inTargetSinceMs = now_ms;
                        }

                        boolean hit_bullseye = angle <= (0.35f * targetAngle);
                        boolean held_steady = same_target && (now_ms - inTargetSinceMs >= 160L);
                        boolean passed_minimum = same_target && (angle > lastTargetAngle);

                        if( targetCallback != null && (hit_bullseye || held_steady || passed_minimum) ) {
                            targetCallback.onAchieved(indx);
                        }

                        has_lastTargetAngle = true;
                        lastTargetIndx = indx;
                        lastTargetAngle = angle;
                    }
                    else if( has_lastTargetAngle && lastTargetIndx == indx ) {
                        // Just exited targetAngle without having fired yet: if still very close, user swept swiftly through apex
                        if( targetCallback != null && angle <= 1.75f * targetAngle ) {
                            targetAchieved = true;
                            targetCallback.onAchieved(indx);
                        }
                        has_lastTargetAngle = false;
                        lastTargetIndx = -1;
                        inTargetSinceMs = 0L;
                    }
                }
                else if( has_lastTargetAngle && lastTargetIndx == indx ) {
                    // Lost upright orientation before triggering: reset ratchet state
                    has_lastTargetAngle = false;
                    lastTargetIndx = -1;
                    inTargetSinceMs = 0L;
                }

                if( angle > tooFarAngle ) {
                    n_too_far++;
                }
            /*if( MyDebug.LOG )
                Log.d(TAG, "targetAchieved? " + targetAchieved);*/
            }
            if( n_too_far > 0 && n_too_far == targetVectors.size() ) {
                if( targetCallback != null ) {
                    targetCallback.onTooFar();
                }
            }
        }
    }

    /*  This returns a 3D vector, that represents the current direction that the device is pointing (looking towards the screen),
     *  relative to when startRecording() was called.
     *  That is, the coordinate system is defined by the device's initial orientation when startRecording() was called:
     *      X: -ve to +ve is left to right
     *      Y: -ve to +ve is down to up
     *      Z: -ve to +ve is out of the screen to behind the screen
     *  So if the device hasn't changed orientation, this will return (0, 0, -1).
     *  (1, 0, 0) means the device has rotated 90 degrees so it's now pointing to the right.
     * @param result An array of length 3 to store the returned vector.
     */
    /*void getRelativeVector(float [] result) {
        setVector(inVector, 0.0f, 0.0f, -1.0f); // vector pointing behind the device's screen
        transformVector(result, currentRotationMatrix, inVector);
    }*/

    /*void getRelativeInverseVector(float [] result) {
        setVector(inVector, 0.0f, 0.0f, -1.0f); // vector pointing behind the device's screen
        transformTransposeVector(result, currentRotationMatrix, inVector);
    }*/

    public void getRelativeInverseVector(float [] out, float [] in) {
        transformTransposeVector(out, currentRotationMatrix, in);
    }

    public void getRelativeInverseVectorGyroOnly(float [] out, float [] in) {
        transformTransposeVector(out, currentRotationMatrixGyroOnly, in);
    }

    public void getRotationMatrix(float [] out) {
        System.arraycopy(currentRotationMatrix, 0, out, 0, 9);
    }

    // for testing

    public void testForceTargetAchieved(int indx) {
        if( MyDebug.LOG )
            Log.d(TAG, "testForceTargetAchieved: " + indx);
        if( targetCallback != null ) {
            targetCallback.onAchieved(indx);
        }
    }
}
