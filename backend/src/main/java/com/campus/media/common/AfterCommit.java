package com.campus.media.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 事务提交后再执行的副作用：专用于写向量库这类网络调用。
 * <p>
 * 放在事务里做的后果是持锁等网络——一次 embedding 慢下去就把整行锁按几十秒，
 * 并发请求会直接报 Lock wait timeout exceeded。提交后执行 + 失败只记日志，
 * 保证「业务已经成功了就别因为索引失败回滚」。
 */
public final class AfterCommit {

    private static final Logger log = LoggerFactory.getLogger(AfterCommit.class);

    private AfterCommit() {
    }

    public static void run(String what, Runnable action) {
        Runnable safe = () -> {
            try {
                action.run();
            } catch (RuntimeException e) {
                log.warn("{}失败，不影响已提交的业务数据：{}", what, e.toString());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    safe.run();
                }
            });
        } else {
            safe.run();
        }
    }
}
