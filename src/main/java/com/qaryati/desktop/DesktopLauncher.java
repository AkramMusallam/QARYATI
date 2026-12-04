package com.qaryati.desktop;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;

@Component
@Profile("dev")
@ConditionalOnProperty(name = "qaryati.desktop.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
class DesktopLauncher {
    private final ObjectMapper json;

    @EventListener
    void openWindow(ApplicationReadyEvent event) {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        ServletWebServerApplicationContext context = (ServletWebServerApplicationContext) event.getApplicationContext();
        int port = context.getWebServer().getPort();
        String contextPath = context.getServletContext().getContextPath();
        DesktopApi api = new DesktopApi(json, "http://127.0.0.1:" + port + contextPath);
        SwingUtilities.invokeLater(() -> {
            try {
                new QaryatiDesktopWindow(api).setVisible(true);
            } catch (RuntimeException ex) {
                log.error("Could not open the Qaryati desktop window", ex);
            }
        });
    }
}
