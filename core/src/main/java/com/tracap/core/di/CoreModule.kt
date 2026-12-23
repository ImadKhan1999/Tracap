package com.tracap.core.di

import android.content.Context
import android.os.Build
import com.tracap.core.capture.PersistingCaptureSink
import com.tracap.core.cert.CertificateManager
import com.tracap.core.net.FlowTable
import com.tracap.core.proxy.CaptureSink
import com.tracap.core.proxy.ProxyChain
import com.tracap.core.rules.AccessControl
import com.tracap.core.rules.BreakpointEngine
import com.tracap.core.rules.CookieManager
import com.tracap.core.rules.MapLocal
import com.tracap.core.rules.MapRemote
import com.tracap.core.rules.MockEngine
import com.tracap.core.rules.Repeater
import com.tracap.core.rules.ReplayEngine
import com.tracap.core.rules.RequestComposer
import com.tracap.core.rules.RequestSender
import com.tracap.core.rules.RewriteEngine
import com.tracap.core.rules.ScriptEngine
import com.tracap.core.rules.TriggerEngine
import com.tracap.core.root.RootManager
import com.tracap.core.throttle.NetworkThrottler
import com.tracap.core.tls.TlsInterceptor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Provides the single-instance core engines for injection across the app. */
@Module
@InstallIn(SingletonComponent::class)
object CoreModule {

    @Provides @Singleton
    fun provideCertificateManager(@ApplicationContext ctx: Context): CertificateManager =
        CertificateManager(ctx.filesDir)

    @Provides @Singleton
    fun provideTlsInterceptor(certManager: CertificateManager): TlsInterceptor =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            TlsInterceptor(certManager, serverProvider = TlsInterceptor.bundledProvider())
        } else {
            TlsInterceptor(certManager)
        }

    @Provides @Singleton
    fun provideProxyChain(): ProxyChain = ProxyChain()

    @Provides @Singleton
    fun provideFlowTable(): FlowTable = FlowTable()

    @Provides @Singleton
    fun provideThrottler(): NetworkThrottler = NetworkThrottler()

    @Provides @Singleton
    fun provideRequestSender(): RequestSender = RequestSender()

    @Provides @Singleton
    fun provideAccessControl(): AccessControl = AccessControl()

    @Provides @Singleton
    fun provideRewriteEngine(): RewriteEngine = RewriteEngine()

    @Provides @Singleton
    fun provideScriptEngine(): ScriptEngine = ScriptEngine()

    @Provides @Singleton
    fun provideBreakpointEngine(): BreakpointEngine = BreakpointEngine()

    @Provides @Singleton
    fun provideMockEngine(): MockEngine = MockEngine()

    @Provides @Singleton
    fun provideMapLocal(): MapLocal = MapLocal()

    @Provides @Singleton
    fun provideMapRemote(): MapRemote = MapRemote()

    @Provides @Singleton
    fun provideTriggerEngine(): TriggerEngine = TriggerEngine()

    @Provides @Singleton
    fun provideCookieManager(): CookieManager = CookieManager()

    @Provides @Singleton
    fun provideRepeater(sender: RequestSender): Repeater = Repeater(sender)

    @Provides @Singleton
    fun provideReplayEngine(sender: RequestSender): ReplayEngine = ReplayEngine(sender)

    @Provides @Singleton
    fun provideRequestComposer(sender: RequestSender): RequestComposer = RequestComposer(sender)

    @Provides @Singleton
    fun provideRootManager(@ApplicationContext ctx: Context, certManager: CertificateManager): RootManager =
        RootManager(ctx, certManager)

    @Provides @Singleton
    fun provideCaptureSink(impl: PersistingCaptureSink): CaptureSink = impl
}
