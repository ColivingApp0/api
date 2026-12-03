package com.coliving.api.shared.mail

import java.util.concurrent.Executor
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableAsync
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor

/**
 * Dedicated, bounded executor for outbound e-mail.
 *
 * Registration and password-reset requests must not wait for the SMTP/Firebase
 * handshake, but the queue must stay bounded so a slow provider cannot exhaust
 * the JVM. Delivery failures are logged by the gateway and never roll back the
 * already-persisted account state.
 */
@Configuration
@EnableAsync(proxyTargetClass = true)
class AsyncMailConfig {

    @Bean(name = ["mailExecutor"])
    fun mailExecutor(): Executor =
        ThreadPoolTaskExecutor().apply {
            corePoolSize = 2
            maxPoolSize = 4
            queueCapacity = 500
            setThreadNamePrefix("mail-")
            setWaitForTasksToCompleteOnShutdown(true)
            setAwaitTerminationSeconds(10)
            initialize()
        }
}
