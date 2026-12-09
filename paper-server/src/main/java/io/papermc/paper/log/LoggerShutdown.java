package io.papermc.paper.log;

import org.apache.logging.log4j.LogManager;

public final class LoggerShutdown {
    private static boolean shutdown;

    private LoggerShutdown() {
    }

    public static synchronized void shutdownLogging() {
        if (shutdown) {
            return;
        }
        shutdown = true;
        io.papermc.paper.log.CustomLogManager.forceReset(); // Reset loggers after shutdown
        LogManager.shutdown(); // Flushes the async appender
        try {
            net.minecrell.terminalconsole.TerminalConsoleAppender.close(); // Use TerminalConsoleAppender
        } catch (final Exception ignored) {
        }
    }
}
