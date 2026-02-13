package org.example.profiler.ui;

import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import org.example.profiler.core.JvmConnector;
import org.example.profiler.core.MetricsCollector;
import org.example.profiler.model.JvmSnapshot;
import org.example.profiler.model.ThreadMetric;

import javax.management.remote.JMXConnector;

public class DashboardScreen {

    private final Screen screen;
    private final String pid;
    private final String name;

    public DashboardScreen(Screen screen, String pid, String name) {
        this.screen = screen;
        this.pid = pid;
        this.name = name;
    }

    public void show() {
        try (JMXConnector connector = JvmConnector.connect(pid)) {
            MetricsCollector collector = new MetricsCollector(connector.getMBeanServerConnection());
            boolean running = true;

            while (running) {
                long startTime = System.currentTimeMillis();

                // 1. Сбор данных
                JvmSnapshot snapshot = collector.capture();

                // 2. Отрисовка
                draw(snapshot);
                screen.refresh();

                // 3. Обработка ввода (Non-blocking loop)
                // Ждем 1 секунду до следующего обновления, но проверяем кнопки каждые 50мс
                while (System.currentTimeMillis() - startTime < 1000) {
                    KeyStroke key = screen.pollInput(); // Не блокирует, возвращает null если нет нажатия
                    if (key != null) {
                        if (key.getKeyType() == KeyType.Escape || (key.getCharacter() != null && key.getCharacter() == 'q')) {
                            running = false;
                            break;
                        }
                    }
                    Thread.sleep(50); // Маленькая пауза, чтобы не грузить CPU UI-потока
                }
            }
        } catch (Exception e) {
            // Если процесс умер или ошибка соединения
            try {
                screen.clear();
                screen.newTextGraphics().putString(1, 1, "Error: " + e.getMessage());
                screen.refresh();
                Thread.sleep(2000);
            } catch (Exception ignored) {}
        }
    }

    private void draw(JvmSnapshot data) {
        screen.clear();
        TextGraphics tg = screen.newTextGraphics();

        // --- HEADER ---
        tg.putString(1, 1, "Monitoring: " + name + " (PID: " + pid + ")");
        tg.putString(1, 2, "--------------------------------------------------");

        tg.putString(1, 4, String.format("Uptime:   %d s", data.uptimeMillis() / 1000));
        tg.putString(1, 5, String.format("Threads:  %d (Daemon: %d)", data.threadCount(), data.daemonThreadCount()));

        // Красим CPU, если нагрузка высокая
        String cpuText = String.format("CPU Load: %.2f %%", data.processCpuLoad() * 100);
        if (data.processCpuLoad() > 0.8) tg.setForegroundColor(com.googlecode.lanterna.TextColor.ANSI.RED);
        tg.putString(1, 6, cpuText);
        tg.setForegroundColor(com.googlecode.lanterna.TextColor.ANSI.DEFAULT);

        long heapUsed = data.heap().getUsed() / 1024 / 1024;
        long heapMax = data.heap().getMax() / 1024 / 1024;
        tg.putString(1, 8, String.format("Heap:     %dMB / %dMB", heapUsed, heapMax));
        drawProgressBar(tg, 1, 9, 30, (double)heapUsed / heapMax);

        // --- GC Info ---
        int row = 11;
        tg.putString(35, 4, "Garbage Collectors:"); // Сдвинем GC вправо, чтобы не мешал
        int gcRow = 5;
        for (var entry : data.gcStats().entrySet()) {
            tg.putString(35, gcRow++, String.format("- %s: %d / %dms",
                    entry.getKey(), entry.getValue().getCollections(), entry.getValue().getTotalTimeMillis()));
        }

        // --- THREAD TABLE (HTOP STYLE) ---
        row = 12;
        tg.putString(1, row++, "PID     State          CPU%   Name");
        tg.putString(1, row++, "-----------------------------------------------------------");

        if (data.topThreads() != null) {
            for (ThreadMetric t : data.topThreads()) {
                if (row >= screen.getTerminalSize().getRows() - 1) break; // Не рисуем за пределами экрана

                String stateShort = t.state().toString();
                if (stateShort.length() > 12) stateShort = stateShort.substring(0, 12);

                String line = String.format("%-7d %-12s %6.1f%%   %s",
                        t.id(), stateShort, t.cpuLoadPercent(), t.name());

                // Подсветка потоков, которые жрут CPU (> 10%)
                if (t.cpuLoadPercent() > 10.0) {
                    tg.setForegroundColor(com.googlecode.lanterna.TextColor.ANSI.RED);
                } else if (t.cpuLoadPercent() > 0.0) {
                    tg.setForegroundColor(com.googlecode.lanterna.TextColor.ANSI.GREEN);
                }

                tg.putString(1, row++, line);
                tg.setForegroundColor(com.googlecode.lanterna.TextColor.ANSI.DEFAULT);
            }
        }

        tg.putString(1, screen.getTerminalSize().getRows() - 1, "[Q] Back/Quit");
    }

    private void drawProgressBar(TextGraphics tg, int x, int y, int width, double percent) {
        tg.putString(x, y, "[");
        int filled = (int) (width * percent);
        for (int i = 0; i < width; i++) {
            char c = (i < filled) ? '#' : ' ';
            tg.putString(x + 1 + i, y, String.valueOf(c));
        }
        tg.putString(x + width + 1, y, "]");
    }
}