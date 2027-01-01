/*
 * Copyright (C) 2014 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.server.policy;

import android.os.Handler;
import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.hardware.TriggerEvent;
import android.hardware.TriggerEventListener;

import java.io.PrintWriter;

/**
 * Watches for wake gesture sensor events then invokes the listener.
 */
public abstract class WakeGestureListener {
    private static final String TAG = "WakeGestureListener";

    private final SensorManager mSensorManager;
    private final Handler mHandler;

    private final Object mLock = new Object();

    private boolean mEnabled;
    private boolean mPausedByMotion;
    private boolean mTriggerRequested;
    private boolean mMotionRequested;
    private boolean mStationaryRequested;
    private Sensor mSensor;
    private Sensor mMotionSensor;
    private Sensor mStationarySensor;

    public WakeGestureListener(Context context, Handler handler) {
        mSensorManager = (SensorManager)context.getSystemService(Context.SENSOR_SERVICE);
        mHandler = handler;

        mSensor = mSensorManager.getDefaultSensor(Sensor.TYPE_WAKE_GESTURE);
        if (mSensor == null) {
            mSensor = mSensorManager.getDefaultSensor(Sensor.TYPE_PICK_UP_GESTURE);
        }
        mMotionSensor = mSensorManager.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION);
        mStationarySensor = mSensorManager.getDefaultSensor(Sensor.TYPE_STATIONARY_DETECT);
    }

    public abstract void onWakeUp();

    public boolean isSupported() {
        synchronized (mLock) {
            return mSensor != null;
        }
    }

    public void requestWakeUpTrigger() {
        synchronized (mLock) {
            if (mSensor == null) {
                return;
            }
            mEnabled = true;
            mPausedByMotion = false;
            cancelStationaryTriggerLocked();
            requestWakeSensorLocked();
            if (mMotionSensor != null && mStationarySensor != null) {
                requestMotionTriggerLocked();
            }
        }
    }

    public void cancelWakeUpTrigger() {
        synchronized (mLock) {
            mEnabled = false;
            mPausedByMotion = false;
            cancelWakeSensorLocked();
            cancelMotionTriggerLocked();
            cancelStationaryTriggerLocked();
        }
    }

    private void requestWakeSensorLocked() {
        if (mSensor != null && !mTriggerRequested) {
            mTriggerRequested = mSensorManager.requestTriggerSensor(mListener, mSensor);
        }
    }

    private void cancelWakeSensorLocked() {
        if (mSensor != null && mTriggerRequested) {
            mTriggerRequested = false;
            mSensorManager.cancelTriggerSensor(mListener, mSensor);
        }
    }

    private void requestMotionTriggerLocked() {
        if (mMotionSensor != null && !mMotionRequested) {
            mMotionRequested = mSensorManager.requestTriggerSensor(mMotionListener, mMotionSensor);
        }
    }

    private void cancelMotionTriggerLocked() {
        if (mMotionSensor != null && mMotionRequested) {
            mMotionRequested = false;
            mSensorManager.cancelTriggerSensor(mMotionListener, mMotionSensor);
        }
    }

    private void requestStationaryTriggerLocked() {
        if (mStationarySensor != null && !mStationaryRequested) {
            mStationaryRequested = mSensorManager.requestTriggerSensor(
                    mStationaryListener, mStationarySensor);
        }
    }

    private void cancelStationaryTriggerLocked() {
        if (mStationarySensor != null && mStationaryRequested) {
            mStationaryRequested = false;
            mSensorManager.cancelTriggerSensor(mStationaryListener, mStationarySensor);
        }
    }

    public void dump(PrintWriter pw, String prefix) {
        synchronized (mLock) {
            pw.println(prefix + TAG);
            prefix += "  ";
            pw.println(prefix + "mEnabled=" + mEnabled);
            pw.println(prefix + "mPausedByMotion=" + mPausedByMotion);
            pw.println(prefix + "mTriggerRequested=" + mTriggerRequested);
            pw.println(prefix + "mMotionRequested=" + mMotionRequested);
            pw.println(prefix + "mStationaryRequested=" + mStationaryRequested);
            pw.println(prefix + "mSensor=" + mSensor);
            pw.println(prefix + "mMotionSensor=" + mMotionSensor);
            pw.println(prefix + "mStationarySensor=" + mStationarySensor);
        }
    }

    private final TriggerEventListener mListener = new TriggerEventListener() {
        @Override
        public void onTrigger(TriggerEvent event) {
            synchronized (mLock) {
                mTriggerRequested = false;
                if (mEnabled && !mPausedByMotion) {
                    mHandler.post(mWakeUpRunnable);
                }
            }
        }
    };

    private final TriggerEventListener mMotionListener = new TriggerEventListener() {
        @Override
        public void onTrigger(TriggerEvent event) {
            synchronized (mLock) {
                mMotionRequested = false;
                if (!mEnabled || mStationarySensor == null) {
                    return;
                }
                // Pause lift-to-wake while walking or traveling until device rests stationary.
                mPausedByMotion = true;
                cancelWakeSensorLocked();
                requestStationaryTriggerLocked();
            }
        }
    };

    private final TriggerEventListener mStationaryListener = new TriggerEventListener() {
        @Override
        public void onTrigger(TriggerEvent event) {
            synchronized (mLock) {
                mStationaryRequested = false;
                if (!mEnabled) {
                    return;
                }
                mPausedByMotion = false;
                requestWakeSensorLocked();
                if (mMotionSensor != null) {
                    requestMotionTriggerLocked();
                }
            }
        }
    };

    private final Runnable mWakeUpRunnable = new Runnable() {
        @Override
        public void run() {
            onWakeUp();
        }
    };
}
