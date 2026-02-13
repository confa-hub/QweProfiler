package org.example.profiler.ui;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import org.example.profiler.core.JvmConnector;
import org.example.profiler.core.MetricsCollector;
import org.example.profiler.model.JvmSnapshot;
import org.example.profiler.model.ThreadMetric;

import javax.management.remote.JMXConnector;
import java.util.List;

public class ThreadsScreen implements ScreenView {

    private final Screen screen;
    private final String pid;
    private int selectedRow = 0; // Для навигации по таблице потоков

    public ThreadsScreen(Screen screen, String pid) {
        this.screen = screen;
        this.pid = pid;
    }

    @Override
    public void show() throws Exception {
        try (JMXConnector connector = JvmConnector.connect(pid)) {
            MetricsCollector collector = new MetricsCollector(connector.getMBeanServerConnection());
            boolean running = true;

            while (running) {
                long start = System.currentTimeMillis();

                // Сбор
                JvmSnapshot snapshot = collector.capture();
                List<ThreadMetric> threads = snapshot.topThreads();

                // Ограничим выбор курсора
                if (threads != null && !threads.isEmpty()) {
                    if (selectedRow >= threads.size()) selectedRow = threads.size() - 1;
                    if (selectedRow < 0) selectedRow = 0;
                }

                // Отрисовка
                draw(snapshot, threads);
                screen.refresh();

                // Input Loop (Non-blocking update style)
                while (System.currentTimeMillis() - start < 1000) {
                    KeyStroke key = screen.pollInput();
                    if (key != null) {
                        if (key.getKeyType() == KeyType.Escape) {
                            running = false;
                            break;
                        } else if (key.getKeyType() == KeyType.ArrowDown) {
                            selectedRow++;
                        } else if (key.getKeyType() == KeyType.ArrowUp) {
                            selectedRow--;
                        } else if (key.getKeyType() == KeyType.Enter) {
                            // ТУТ БУДЕТ ЛОГИКА STACK TRACE
                            // Пока просто заглушка
                            if (threads != null && !threads.isEmpty()) {
                                long threadId = threads.get(selectedRow).id();
                                showStackTrace(connector.getMBeanServerConnection(), threadId);
                            }
                        }
                    }
                    Thread.sleep(50);
                }
            }
        }
    }

    private void draw(JvmSnapshot snapshot, List<ThreadMetric> threads) {
        screen.clear();
        TextGraphics tg = screen.newTextGraphics();

        tg.putString(1, 1, "THREADS MANAGER - Use Arrows to Navigate, Enter to inspect");
        tg.putString(1, 2, "Total: " + snapshot.threadCount() + " Daemon: " + snapshot.daemonThreadCount());

        int headerRow = 4;
        tg.putString(1, headerRow, "PID     State          CPU%   Name");
        tg.putString(1, headerRow + 1, "-----------------------------------------------------------");

        if (threads == null) return;

        int row = headerRow + 2;
        int maxRows = screen.getTerminalSize().getRows() - 2;

        for (int i = 0; i < threads.size(); i++) {
            if (row >= maxRows) break;

            ThreadMetric t = threads.get(i);
            String line = String.format("%-7d %-12s %6.1f%%   %s",
                    t.id(),
                    t.state().toString().substring(0, Math.min(12, t.state().toString().length())),
                    t.cpuLoadPercent(),
                    t.name());

            // Подсветка выбранной строки (курсор)
            if (i == selectedRow) {
                tg.setBackgroundColor(TextColor.ANSI.WHITE);
                tg.setForegroundColor(TextColor.ANSI.BLACK);
            } else {
                tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
                // Подсветка высокой нагрузки
                if (t.cpuLoadPercent() > 20.0) tg.setForegroundColor(TextColor.ANSI.RED);
                else if (t.cpuLoadPercent() > 5.0) tg.setForegroundColor(TextColor.ANSI.YELLOW);
                else tg.setForegroundColor(TextColor.ANSI.GREEN);
            }

            tg.putString(1, row++, line);
        }

        tg.setBackgroundColor(TextColor.ANSI.DEFAULT); // Сброс
    }

    private void showStackTrace(javax.management.MBeanServerConnection mbsc, long threadId) {
        try {
            java.lang.management.ThreadMXBean threadBean = java.lang.management.ManagementFactory.newPlatformMXBeanProxy(
                    mbsc, java.lang.management.ManagementFactory.THREAD_MXBEAN_NAME, java.lang.management.ThreadMXBean.class
            );

            // Получаем инфо о потоке с глубиной стека 100
            java.lang.management.ThreadInfo info = threadBean.getThreadInfo(threadId, 100);

            if (info == null) return;

            java.util.List<String> lines = new java.util.ArrayList<>();
            lines.add("Thread: " + info.getThreadName() + " (ID: " + info.getThreadId() + ")");
            lines.add("State: " + info.getThreadState());
            lines.add("------------------------------------------------");

            for (StackTraceElement element : info.getStackTrace()) {
                lines.add("at " + element.toString());
            }

            new TextViewerScreen(screen, "Stack Trace: " + info.getThreadName(), lines).show();

        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}