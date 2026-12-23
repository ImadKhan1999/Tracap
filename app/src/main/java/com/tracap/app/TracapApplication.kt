package com.tracap.app

import android.app.Application
import com.tracap.app.rules.RuleEngineBinder
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class TracapApplication : Application() {

    @Inject lateinit var ruleEngineBinder: RuleEngineBinder

    override fun onCreate() {
        super.onCreate()
        // Load saved rules and capture settings into the engines the proxy uses.
        ruleEngineBinder.start()
    }
}
