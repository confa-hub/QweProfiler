package org.example.profiler.ui;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import org.example.profiler.core.AttachService;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class HeapHistogramScreen {

    private final Screen screen;
    private final String pid;

    private int selectedRow = 0;
    private int scrollOffset = 0;

    private boolean humanReadableBytes = true; // Переключатель [U]nits
    private String filterText = "";
    private boolean isFiltering = false;

    private List<AttachService.ClassRecord> allRecords = new ArrayList<>();
    private List<AttachService.ClassRecord> displayedRecords = new ArrayList<>();

    public HeapHistogramScreen(Screen screen, String pid) {
        this.screen = screen;
        this.pid = pid;
    }

    public void show() throws Exception {
        loadData();

        while (true) {
            drawUI();
            screen.refresh();

            KeyStroke key = screen.readInput(); // Здесь readInput норм, так как данные статические

            if (isFiltering) {
                if (key.getKeyType() == KeyType.Enter || key.getKeyType() == KeyType.Escape) {
                    isFiltering = false;
                } else if (key.getKeyType() == KeyType.Backspace) {
                    if (!filterText.isEmpty()) filterText = filterText.substring(0, filterText.length() - 1);
                } else if (key.getCharacter() != null) {
                    filterText += key.getCharacter();
                }
                applyFilter();
                continue;
            }

            if (key.getKeyType() == KeyType.Escape || (key.getCharacter() != null && key.getCharacter() == 'q')) {
                break;
            } else if (key.getCharacter() != null && Character.toLowerCase(key.getCharacter()) == 'u') {
                humanReadableBytes = !humanReadableBytes; // Переключаем формат
            } else if (key.getCharacter() != null && Character.toLowerCase(key.getCharacter()) == 'r') {
                loadData(); // Перезагружаем гистограмму
            } else if (key.getCharacter() != null && key.getCharacter() == '/') {
                isFiltering = true;
            } else if (key.getKeyType() == KeyType.ArrowDown) {
                if (selectedRow < displayedRecords.size() - 1) selectedRow++;
            } else if (key.getKeyType() == KeyType.ArrowUp) {
                if (selectedRow > 0) selectedRow--;
            }
        }
    }

    private void loadData() throws Exception {
        screen.clear();
        screen.newTextGraphics().putString(2, 2, "Loading Heap Histogram... Please wait...");
        screen.refresh();

        try {
            allRecords = AttachService.getHeapHistogram(pid);
            applyFilter();
        } catch (Exception e) {
            new TextViewerScreen(screen, "Error", List.of(e.toString())).show();
        }
    }

    private void applyFilter() {
        if (filterText.isEmpty()) {
            displayedRecords = new ArrayList<>(allRecords);
        } else {
            String f = filterText.toLowerCase();
            displayedRecords = allRecords.stream()
                    .filter(r -> demangle(r.className()).toLowerCase().contains(f))
                    .collect(Collectors.toList());
        }
        selectedRow = 0;
        scrollOffset = 0;
    }

    private void drawUI() {
        screen.clear();
        TextGraphics tg = screen.newTextGraphics();
        int width = screen.getTerminalSize().getColumns();
        int height = screen.getTerminalSize().getRows();

        // --- HEADER ---
        tg.setForegroundColor(TextColor.ANSI.CYAN);
        tg.putString(1, 1, "HEAP HISTOGRAM - Top classes by memory usage");
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);

        String stats = String.format("Total Classes: %,d", allRecords.size());
        if (isFiltering) stats += " | SEARCHING: " + filterText + "_";
        tg.putString(1, 2, stats);

        // --- ТАБЛИЦА (Шапка) ---
        int headerRow = 4;
        tg.setForegroundColor(TextColor.ANSI.YELLOW);
        tg.putString(1, headerRow, String.format("%-6s %-12s %-12s %s", "RANK", "INSTANCES", humanReadableBytes ? "SIZE" : "BYTES", "CLASS NAME"));
        tg.putString(1, headerRow + 1, "-".repeat(width - 2));

        // --- ТАБЛИЦА (Тело) ---
        int listStart = headerRow + 2;
        int visibleRows = height - listStart - 1;

        // Скроллинг
        if (selectedRow >= scrollOffset + visibleRows) scrollOffset = selectedRow - visibleRows + 1;
        if (selectedRow < scrollOffset) scrollOffset = selectedRow;

        if (displayedRecords.isEmpty()) {
            tg.setForegroundColor(TextColor.ANSI.RED);
            tg.putString(1, listStart, "No classes match the filter.");
        }

        for (int i = 0; i < visibleRows; i++) {
            int idx = scrollOffset + i;
            if (idx >= displayedRecords.size()) break;

            AttachService.ClassRecord r = displayedRecords.get(idx);

            // Форматируем данные
            String instancesStr = String.format("%,d", r.instances());
            String bytesStr = formatBytes(r.bytes(), humanReadableBytes);
            String className = demangle(r.className());

            String line = String.format("%-6d %-12s %-12s %s", r.rank(), instancesStr, bytesStr, className);
            if (line.length() > width - 2) line = line.substring(0, width - 4) + "...";

            // Раскраска
            if (idx == selectedRow) {
                tg.setBackgroundColor(TextColor.ANSI.WHITE);
                tg.setForegroundColor(TextColor.ANSI.BLACK);
            } else {
                tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
                // Подсветка "пожирателей памяти" (> 50MB красным, > 10MB желтым)
                if (r.bytes() > 50 * 1024 * 1024) tg.setForegroundColor(TextColor.ANSI.RED);
                else if (r.bytes() > 10 * 1024 * 1024) tg.setForegroundColor(TextColor.ANSI.YELLOW);
                else tg.setForegroundColor(TextColor.ANSI.GREEN);
            }

            tg.putString(1, listStart + i, line);
        }

        // --- FOOTER ---
        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
        tg.setForegroundColor(TextColor.ANSI.YELLOW);
        String help = isFiltering ? " [Enter] Apply Search  [Esc] Cancel " : " [/] Search  [U] Toggle Units (KB/MB)  [R] Refresh  [Q/Esc] Back ";
        tg.putString(0, height - 1, String.format("%-" + width + "s", help));
    }

    // --- МАГИЯ 1: Перевод в мегабайты ---
    private String formatBytes(long bytes, boolean humanReadable) {
        if (!humanReadable) return String.format("%,d", bytes);
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        if (bytes < 1024 * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
        return String.format("%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }

    // --- МАГИЯ 2: Перевод JVM сигнатур в нормальный Java код ---
    private String demangle(String className) {
        if (!className.startsWith("[")) return className;

        int arrayDepth = 0;
        while (arrayDepth < className.length() && className.charAt(arrayDepth) == '[') arrayDepth++;

        String type = className.substring(arrayDepth);
        String brackets = "[]".repeat(arrayDepth);

        return switch (type) {
            case "B" -> "byte" + brackets;
            case "C" -> "char" + brackets;
            case "I" -> "int" + brackets;
            case "Z" -> "boolean" + brackets;
            case "J" -> "long" + brackets;
            case "D" -> "double" + brackets;
            case "F" -> "float" + brackets;
            case "S" -> "short" + brackets;
            default -> {
                if (type.startsWith("L") && type.endsWith(";")) {
                    yield type.substring(1, type.length() - 1) + brackets;
                }
                yield className;
            }
        };
    }
}