package com.mistrysiddh

import android.app.job.JobParameters
import android.app.job.JobService

/** Runs about once a week, even when the app is closed. It only looks, and tells the person if there is something new. */
class UpdateJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val context = applicationContext
        Thread {
            runCatching { Updates.weeklyCheck(context) }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters) = false
}
