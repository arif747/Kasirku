package com.example.ui.components

import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.BuildConfig
import com.example.R
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.banner.AdSize
import com.google.android.libraries.ads.mobile.sdk.banner.AdView
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAd
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAdRequest
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val AD_TAG = "KasirAdMobBanner"
private const val SAMPLE_TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
private const val SAMPLE_TEST_BANNER_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"
private val mobileAdsInitMutex = Mutex()

fun resolveAdMobAppId(context: Context): String {
    return context.getString(R.string.admob_app_id).ifBlank { SAMPLE_TEST_APP_ID }
}

fun resolveAdMobBannerUnitId(context: Context): String {
    if (BuildConfig.DEBUG) return SAMPLE_TEST_BANNER_UNIT_ID
    return context.getString(R.string.admob_banner_unit_id).ifBlank { SAMPLE_TEST_BANNER_UNIT_ID }
}

suspend fun ensureMobileAdsInitialized(context: Context) {
    withContext(Dispatchers.IO) {
        mobileAdsInitMutex.withLock {
            runCatching {
                if (!MobileAds.isInitialized) {
                    val appId = resolveAdMobAppId(context.applicationContext)
                    MobileAds.initialize(
                        context.applicationContext,
                        InitializationConfig.Builder(appId).build(),
                    ) {
                        Log.d(AD_TAG, "MobileAds initialized cleanly.")
                    }
                }
            }.onFailure { err ->
                Log.w(AD_TAG, "MobileAds initialization skipped", err)
            }
        }
    }
}

@Composable
fun AdMobBannerBar(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var adLoadFailed by remember { mutableStateOf(false) }

    if (adLoadFailed) return

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .testTag("admob_banner_container"),
    ) {
        val widthDp = maxWidth.value.toInt().coerceIn(320, 728)
        val adSize = remember(context, widthDp) {
            runCatching {
                AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp)
            }.getOrElse { AdSize.BANNER }
        }
        val bannerHeightDp = adSize.height.takeIf { it > 0 }?.dp ?: 50.dp
        val adUnitId = remember(context) { resolveAdMobBannerUnitId(context) }
        val adView = remember(context) { AdView(context) }

        DisposableEffect(adView) {
            onDispose {
                runCatching { adView.destroy() }
            }
        }

        LaunchedEffect(adView, adUnitId, adSize) {
            ensureMobileAdsInitialized(context)
            runCatching {
                val request = BannerAdRequest.Builder(adUnitId, adSize).build()
                adView.loadAd(
                    request,
                    object : AdLoadCallback<BannerAd> {
                        override fun onAdLoaded(ad: BannerAd) {
                            adLoadFailed = false
                            Log.d(AD_TAG, "Banner ad loaded.")
                        }

                        override fun onAdFailedToLoad(adError: LoadAdError) {
                            Log.w(AD_TAG, "Banner ad failed to load: $adError")
                            adLoadFailed = true
                        }
                    },
                )
            }.onFailure { err ->
                Log.w(AD_TAG, "Banner ad request error", err)
                adLoadFailed = true
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(bannerHeightDp),
                ) {
                    AndroidView(
                        factory = { adView },
                        modifier = Modifier.wrapContentSize(),
                    )
                }
            }
        }
    }
}
