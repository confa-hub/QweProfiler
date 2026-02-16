package org.example.profiler.ui.screen;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import org.example.profiler.core.JvmConnector;

import javax.management.MBeanServerConnection;
import javax.management.ObjectName;
import javax.management.remote.JMXConnector;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public class JdbcProfilerScreen { // Implements ScreenView если нужно

    private final Screen screen;
    private final String pid;
    // Это адрес, по которому мы ищем статистику.
    // Если в приложении нет MBean с таким именем, мы просто покажем заглушку.
    private final String mbeanName = "org.example.test:type=SqlStats";

    private int selectedRow = 0;
    private int scrollOffset = 0;

    private record QueryRow(String sql, long count, long totalTime, double avgTime, String example) {}

    public JdbcProfilerScreen(Screen screen, String pid) {
        this.screen = screen;
        this.pid = pid;
    }

    public void show() throws Exception {
        try (JMXConnector connector = JvmConnector.connect(pid)) {
            MBeanServerConnection mbsc = connector.getMBeanServerConnection();
            ObjectName objectName = new ObjectName(mbeanName);

            boolean running = true;
            while (running) {
                screen.clear();
                TextGraphics tg = screen.newTextGraphics();
                int height = screen.getTerminalSize().getRows();
                int width = screen.getTerminalSize().getColumns();

                List<QueryRow> rows = new ArrayList<>();
                boolean isConnected = false;

                // 1. Попытка получить данные (безопасно)
                try {
                    if (mbsc.isRegistered(objectName)) {
                        @SuppressWarnings("unchecked")
                        Map<String, String> rawStats = (Map<String, String>) mbsc.getAttribute(objectName, "QueryStats");
                        rows = parseAndSort(rawStats);
                        isConnected = true;
                    }
                } catch (Exception e) {
                    // Игнорируем ошибки связи при опросе, просто считаем что данных нет
                }

                // 2. Отрисовка
                if (isConnected) {
                    drawTable(tg, rows, width, height);
                } else {
                    drawErrorPlaceholder(tg, width, height);
                }

                screen.refresh();

                // 3. Обработка ввода (ВЫНЕСЕНА ИЗ БЛОКА ELSE!)
                long startLoop = System.currentTimeMillis();
                // Цикл ждет 1 секунду, опрашивая клавиши каждые 20мс
                while (System.currentTimeMillis() - startLoop < 1000) {
                    KeyStroke key = screen.pollInput();
                    if (key != null) {
                        if (key.getKeyType() == KeyType.Escape || (key.getCharacter() != null && key.getCharacter() == 'q')) {
                            running = false;
                            break;
                        }

                        // Логика работает только если есть данные
                        if (isConnected && !rows.isEmpty()) {
                            if (key.getCharacter() != null && (key.getCharacter() == 'r' || key.getCharacter() == 'R')) {
                                try { mbsc.invoke(objectName, "reset", null, null); } catch (Exception ignored) {}
                                selectedRow = 0;
                                scrollOffset = 0;
                            }
                            else if (key.getKeyType() == KeyType.ArrowDown) {
                                if (selectedRow < rows.size() - 1) selectedRow++;
                                int visibleRows = height - 6;
                                if (selectedRow >= scrollOffset + visibleRows) {
                                    scrollOffset = selectedRow - visibleRows + 1;
                                }
                            } else if (key.getKeyType() == KeyType.ArrowUp) {
                                if (selectedRow > 0) selectedRow--;
                                if (selectedRow < scrollOffset) {
                                    scrollOffset = selectedRow;
                                }
                            }
                            else if (key.getKeyType() == KeyType.Enter) {
                                String realSql = rows.get(selectedRow).example();
                                new TextViewerScreen(screen, "Last Executed SQL", Arrays.asList(realSql)).show();
                            }
                        }
                    }
                    Thread.sleep(20); // Не грузим процессор
                }
            }
        } catch (Exception e) {
            // Глобальная ошибка соединения (например, процесс умер)
            screen.clear();
            screen.newTextGraphics().putString(2, 2, "Connection Error: " + e.getMessage());
            screen.refresh();
            Thread.sleep(2000);
        }
    }

    private void drawErrorPlaceholder(TextGraphics tg, int width, int height) {
        tg.setForegroundColor(TextColor.ANSI.RED);
        tg.putString(2, 2, "JDBC Monitor: MBean '" + mbeanName + "' not found.");

        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
        tg.putString(2, 4, "SQL Monitoring requires a custom agent or MBean in the target app.");
        tg.putString(2, 5, "Standard JDBC drivers do not expose SQL stats via JMX automatically.");

        tg.setForegroundColor(TextColor.ANSI.YELLOW);
        tg.putString(2, height - 2, "[Q/Esc] Back to Menu");
    }

    private void drawTable(TextGraphics tg, List<QueryRow> rows, int width, int height) {
        tg.putString(1, 1, "JDBC MONITOR - Live SQL Statistics");
        tg.putString(1, 2, "-".repeat(width - 2));
        tg.putString(1, 3, String.format("%-45s | %-8s | %-10s | %-8s", "Query (Snippet)", "Count", "Total(ms)", "Avg(ms)"));
        tg.putString(1, 4, "-".repeat(width - 2));

        int visibleHeight = height - 7;
        int startY = 5;

        // Валидация скролла (если данные изменились и список уменьшился)
        if (selectedRow >= rows.size()) selectedRow = Math.max(0, rows.size() - 1);
        if (scrollOffset > selectedRow) scrollOffset = selectedRow;

        if (rows.isEmpty()) {
            tg.putString(2, 6, "No queries captured yet.");
        }

        for (int i = 0; i < visibleHeight; i++) {
            int index = scrollOffset + i;
            if (index >= rows.size()) break;

            QueryRow row = rows.get(index);
            String sql = row.sql();
            if (sql.length() > 43) sql = sql.substring(0, 40) + "...";

            String line = String.format("%-45s | %-8d | %-10d | %-8.1f",
                    sql, row.count(), row.totalTime(), row.avgTime());

            if (index == selectedRow) {
                tg.setBackgroundColor(TextColor.ANSI.WHITE);
                tg.setForegroundColor(TextColor.ANSI.BLACK);
            } else {
                tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
                if (row.avgTime() > 500) tg.setForegroundColor(TextColor.ANSI.RED);
                else if (row.avgTime() > 250) tg.setForegroundColor(TextColor.ANSI.YELLOW);
                else tg.setForegroundColor(TextColor.ANSI.GREEN);
            }

            tg.putString(1, startY + i, line);
        }

        // Футер
        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
        tg.setForegroundColor(TextColor.ANSI.YELLOW);
        String footer = String.format("[Esc] Back  [R] Reset  [Enter] Full Query  Row: %d/%d",
                rows.isEmpty() ? 0 : selectedRow + 1, rows.size());
        tg.putString(1, height - 1, footer);
    }

    private List<QueryRow> parseAndSort(Map<String, String> rawStats) {
        if (rawStats == null) return Collections.emptyList();
        List<QueryRow> list = new ArrayList<>();
        // ... (Твой код парсинга без изменений) ...
        for (Map.Entry<String, String> entry : rawStats.entrySet()) {
            try {
                String[] parts = entry.getValue().split(";");
                if (parts.length >= 3) {
                    long count = Long.parseLong(parts[0]);
                    long total = Long.parseLong(parts[1]);
                    double avg = Double.parseDouble(parts[2].replace(',', '.'));
                    String example = (parts.length >= 4) ? parts[3] : entry.getKey();
                    list.add(new QueryRow(entry.getKey(), count, total, avg, example));
                }
            } catch (Exception ignored) {}
        }
        list.sort(Comparator.comparingLong(QueryRow::totalTime).reversed());
        return list;
    }
}