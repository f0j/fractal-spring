package foj.fractal.configuration;

import foj.fractal.jdk.JdkServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Runs the {@link JdkServer} inside the Spring application, on its own port, so both approaches can be compared side by
 * side. This is the only class that knows about both.
 */
@Component
public class JdkServerConfig implements SmartLifecycle {

    private static final Logger LOG = LoggerFactory.getLogger(JdkServerConfig.class);

    private final int port;
    private JdkServer server;

    public JdkServerConfig(
            @Value("${" + JdkServer.PORT_PROPERTY + ":" + JdkServer.DEFAULT_PORT + "}") final int port) {

        this.port = port;
    }

    @Override
    public void start() {
        try {
            final JdkServer started = new JdkServer(port);
            started.start();
            server = started;
        } catch (final IOException e) {
            // The rest of the application does not need it.
            LOG.warn("JDK server not started on port {}: {}", port, e.getMessage());
        }
    }

    @Override
    public void stop() {
        server.stop();
        server = null;
    }

    @Override
    public boolean isRunning() {
        return server != null;
    }
}
