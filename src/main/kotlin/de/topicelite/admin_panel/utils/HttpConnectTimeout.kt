package de.topicelite.admin_panel.utils

import org.apache.hc.client5.http.config.ConnectionConfig
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder
import org.apache.hc.client5.http.io.HttpClientConnectionManager
import org.apache.hc.core5.util.Timeout

/**
 * Connection pool (with the Apache client's default limits) whose connections give up after [connectTimeout]
 * while connecting. Successor of the deprecated `RequestConfig.setConnectTimeout`; the response timeout stays
 * in the client's `RequestConfig`.
 */
fun connectionManagerWithConnectTimeout(connectTimeout: Timeout): HttpClientConnectionManager =
    PoolingHttpClientConnectionManagerBuilder.create()
        .setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(connectTimeout).build())
        .build()
