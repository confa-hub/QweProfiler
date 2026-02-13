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
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public class JdbcProfilerScreen implements ScreenView {

    private final Screen screen;
    private final String pid;
    private final String mbeanName = "org.example.test:type=SqlStats";

    // Состояние навигации
    private int selectedRow = 0;
    private int scrollOffset = 0;

    // Внутренний класс для удобной сортировки
    private record QueryRow(String sql, long count, long totalTime, double avgTime) {}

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
                    // 1. Получаем данные
                    @SuppressWarnings("unchecked")
                    Map<String, String> rawStats = (Map<String, String>) mbsc.getAttribute(objectName, "QueryStats");

                    // 2. Преобразуем в список объектов
                    List<QueryRow> rows = parseAndSort(rawStats);

                    // 3. Рисуем таблицу с учетом скролла
                    drawTable(tg, rows);

                    // 4. Обработка кнопок навигации
                    // Input loop внутри основного цикла для отзывчивости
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
                if (parts.length >= 3) {
                    long count = Long.parseLong(parts[0]);
                    long total = Long.parseLong(parts[1]);
                    // Avg считаем сами для точности или берем из строки, но лучше парсить double
                    double avg = Double.parseDouble(parts[2].replace(',', '.')); // Защита от локали
                    list.add(new QueryRow(entry.getKey(), count, total, avg));
                }
            } catch (Exception e) {
                // ignore invalid rows
            }
        }
        // Сортировка: Сначала по TotalTime (самые тяжелые), потом по Count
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
        int visibleHeight = height - 6; // Заголовок (4) + Футер (1) + запас
        int startY = 5;

        // Защита границ
        if (selectedRow >= rows.size()) selectedRow = Math.max(0, rows.size() - 1);
        if (scrollOffset > selectedRow) scrollOffset = selectedRow;

        for (int i = 0; i < visibleHeight; i++) {
            int index = scrollOffset + i;
            if (index >= rows.size()) break;

            QueryRow row = rows.get(index);
            String sql = row.sql();

            // Обрезаем длинный SQL
            if (sql.length() > 43) sql = sql.substring(0, 40) + "...";

            String line = String.format("%-45s | %-8d | %-10d | %-8.1f",
                    sql, row.count(), row.totalTime(), row.avgTime());

            // Подсветка курсора
            if (index == selectedRow) {
                tg.setBackgroundColor(TextColor.ANSI.WHITE);
                tg.setForegroundColor(TextColor.ANSI.BLACK);
            } else {
                tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
                // Красим медленные запросы
                if (row.avgTime() > 100) tg.setForegroundColor(TextColor.ANSI.RED); // >100ms
                else tg.setForegroundColor(TextColor.ANSI.GREEN);
            }

            tg.putString(1, startY + i, line);
        }

        // Footer
        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
        tg.putString(1, height - 1, String.format("[Esc] Back  [R] Reset  Row: %d/%d", selectedRow + 1, rows.size()));
    }
}