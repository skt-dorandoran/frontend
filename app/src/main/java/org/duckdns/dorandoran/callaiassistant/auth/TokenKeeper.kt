package org.duckdns.dorandoran.callaiassistant.auth

import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** 백그라운드에서 기기를 등록하고 토큰을 갱신한다. [executor]는 스레드가 하나여야 한다. */
class TokenKeeper(private val auth: AuthRepository, private val executor: ScheduledExecutorService) {
    private var retry: ScheduledFuture<*>? = null

    /** 토큰이 없거나 오래됐으면 새로 받는다. 등록하지 못하면 간격을 늘려 다시 시도한다. */
    fun check() = executor.execute { prepare() }

    /** 앞서 실패해 기다리거나 멈춘 상태여도 바로 다시 시도한다. */
    fun retryNow() = executor.execute {
        auth.allowRegister()
        prepare()
    }

    private fun prepare() {
        retry?.cancel(false)
        retry = null
        auth.refreshIfNeeded()
        if (auth.ensureToken() != null) return
        auth.registerDelayMs()?.let { retry = executor.schedule(Runnable { prepare() }, it, TimeUnit.MILLISECONDS) }
    }
}
