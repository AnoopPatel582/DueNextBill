package com.anooppatel.cardtracker

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/** The app process. @HiltAndroidApp makes Hilt build its object graph when the app starts. */
@HiltAndroidApp
class DueNextBillApp : Application()