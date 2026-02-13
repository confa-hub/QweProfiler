package org.example.profiler.ui;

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
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public class JdbcProfilerScreen implements ScreenView {

    private final Screen screen;
    private final String pid;
    private final String mbeanName = "org.example.test:type=SqlStats";

    private int selectedRow = 0;
    private int scrollOffset = 0;

    private record QueryRow(String sql, long count, long totalTime, double avgTime, String example) {}
    public JdbcProfilerScreen(Screen screen, String pid) {
        this.screen = screen;
        this.pid = pid;
    }

    @Override
    public void show() throws Exception {
        try (JMXConnector connector = JvmConnector.connect(pid)) {
            MBeanServerConnection mbsc = connector.getMBeanServerConnection();
            ObjectName objectName = new ObjectName(mbeanName);

            boolean running = true;
            while (running) {
                screen.clear();
                TextGraphics tg = screen.newTextGraphics();

                if (!mbsc.isRegistered(objectName)) {
                    drawError(tg);
                } else {
                    @SuppressWarnings("unchecked")
                    Map<String, String> rawStats = (Map<String, String>) mbsc.getAttribute(objectName, "QueryStats");
                    List<QueryRow> rows = parseAndSort(rawStats);

                    drawTable(tg, rows);

                    long startLoop = System.currentTimeMillis();
                    while (System.currentTimeMillis() - startLoop < 1000) {
                        KeyStroke key = screen.pollInput();
                        if (key != null) {
                            if (key.getKeyType() == KeyType.Escape || (key.getCharacter() != null && key.getCharacter() == 'q')) {
                                running = false;
                                break;
                            } else if (key.getCharacter() != null && (key.getCharacter() == 'r' || key.getCharacter() == 'R')) {
                                mbsc.invoke(objectName, "reset", null, null);
                                selectedRow = 0;
                                scrollOffset = 0;
                            }
                            // --- НАВИГАЦИЯ ---
                            else if (key.getKeyType() == KeyType.ArrowDown) {
                                if (selectedRow < rows.size() - 1) selectedRow++;
                                int visibleRows = screen.getTerminalSize().getRows() - 6;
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
                                if (!rows.isEmpty() && selectedRow < rows.size()) {
                                    String realSql = rows.get(selectedRow).example();
                                    new TextViewerScreen(screen, "Last Executed SQL", Arrays.asList(realSql)).show();
                                }
                            }
                        }
                        Thread.sleep(20);
                    }
                }

                if (!running) break;
                screen.refresh();
            }
        } catch (Exception e) {
            screen.clear();
            screen.newTextGraphics().putString(2,2, "Error: " + e.getMessage());
            screen.refresh();
            Thread.sleep(2000);
        }
    }

    private List<QueryRow> parseAndSort(Map<String, String> rawStats) {
        List<QueryRow> list = new ArrayList<>();
        for (Map.Entry<String, String> entry : rawStats.entrySet()) {
            try {
                String[] parts = entry.getValue().split(";");
                // Теперь ожидаем 4 части, но совместимость оставим
                if (parts.length >= 3) {
                    long count = Long.parseLong(parts[0]);
                    long total = Long.parseLong(parts[1]);
                    double avg = Double.parseDouble(parts[2].replace(',', '.'));

                    String example = (parts.length >= 4) ? parts[3] : entry.getKey();

                    list.add(new QueryRow(entry.getKey(), count, total, avg, example));
                }
            } catch (Exception e) {
                // ignore
            }
        }
        list.sort(Comparator.comparingLong(QueryRow::totalTime).reversed());
        return list;
    }

    private void drawError(TextGraphics tg) {
        tg.setForegroundColor(TextColor.ANSI.RED);
        tg.putString(2, 2, "JDBC Monitor MBean not found!");
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
    }

    private void drawTable(TextGraphics tg, List<QueryRow> rows) {
        tg.putString(1, 1, "JDBC MONITOR - Live SQL Statistics");
        tg.putString(1, 2, "--------------------------------------------------------------------------------");
        tg.putString(1, 3, String.format("%-45s | %-8s | %-10s | %-8s", "Query", "Count", "Total(ms)", "Avg(ms)"));
        tg.putString(1, 4, "--------------------------------------------------------------------------------");

        int height = screen.getTerminalSize().getRows();
        int visibleHeight = height - 6;
        int startY = 5;

        if (selectedRow >= rows.size()) selectedRow = Math.max(0, rows.size() - 1);
        if (scrollOffset > selectedRow) scrollOffset = selectedRow;

        for (int i = 0; i < visibleHeight; i++) {
            int index = scrollOffset + i;
            if (index >= rows.size()) break;

            QueryRow row = rows.get(index);
            String sql = row.sql();

            // Обрезка для таблицы
            if (sql.length() > 43) sql = sql.substring(0, 40) + "...";

            String line = String.format("%-45s | %-8d | %-10d | %-8.1f",
                    sql, row.count(), row.totalTime(), row.avgTime());

            // Подсветка курсора (белая полоса)
            if (index == selectedRow) {
                tg.setBackgroundColor(TextColor.ANSI.WHITE);
                tg.setForegroundColor(TextColor.ANSI.BLACK);
            } else {
                tg.setBackgroundColor(TextColor.ANSI.DEFAULT);

                if (row.avgTime() > 500) {
                    // Очень медленно (> 300мс) -> Красный
                    tg.setForegroundColor(TextColor.ANSI.RED);
                } else if (row.avgTime() > 250) {
                    // Средне (100-300мс) -> Желтый
                    tg.setForegroundColor(TextColor.ANSI.YELLOW);
                } else {
                    // Быстро (< 100мс) -> Зеленый
                    tg.setForegroundColor(TextColor.ANSI.GREEN);
                }
            }

            tg.putString(1, startY + i, line);
        }

        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
        // Добавил подсказку про Enter
        tg.putString(1, height - 1, String.format("[Esc] Back  [R] Reset  [Enter] Full Query  Row: %d/%d", selectedRow + 1, rows.size()));
    }
}