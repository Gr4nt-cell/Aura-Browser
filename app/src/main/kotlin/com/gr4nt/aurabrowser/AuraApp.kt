package com.gr4nt.aurabrowser

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * Kept deliberately empty: GeckoView's content processes also create this class, and anything
 * started here would slow every one of them. The engine starts lazily on the first page load.
 */
@HiltAndroidApp
class AuraApp : Application()
