package io.github.muxue1230.mi.api;

import org.jetbrains.annotations.ApiStatus;

/** 每次订阅单独返回一个句柄。可重复关闭，不影响同一监听者的其他订阅。@since 0.9.0 */
@ApiStatus.Experimental
@FunctionalInterface
public interface Subscription extends AutoCloseable {
    @Override
    void close();
}
