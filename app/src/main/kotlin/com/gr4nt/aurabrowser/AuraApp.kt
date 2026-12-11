package com.gr4nt.aurabrowser

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/** Kept empty so cold start stays fast; the engine and filter lists start lazily. */
@HiltAndroidApp
class AuraApp : Application()
