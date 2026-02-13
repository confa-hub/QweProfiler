package org.example.profiler.ui;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import com.sun.tools.attach.VirtualMachine;
import com.sun.tools.attach.VirtualMachineDescriptor;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class ProcessSelectorScreen {

    private final Screen screen;
    private List<VirtualMachineDescriptor> allVms;
    private List<VirtualMachineDescriptor> displayedVms;

    private int selectedIndex = 0;
    private int scrollOffset = 0; // 🔥 Смещение прокрутки

    private String filterText = "";
    private boolean isFiltering = false;

    public ProcessSelectorScreen(Screen screen) {
        this.screen = screen;
    }

    public void show() throws Exception {
        refreshList();

        while (true) {
            screen.clear();
            TextGraphics tg = screen.newTextGraphics();
            int width = screen.getTerminalSize().getColumns();
            int height = screen.getTerminalSize().getRows();

            // --- 1. ЛОГОТИП (Строки 0-4) ---
            tg.setForegroundColor(TextColor.ANSI.GREEN);
            tg.putString(1, 0, "  ____           ____             __ _ _           ");
            tg.putString(1, 1, " / ___| __ _ ___|  _ \\ _ __ ___  / _(_) | ___ _ __ ");
            tg.putString(1, 2, "| |  _ / _` |_  / |_) | '__/ _ \\| |_| | |/ _ \\ '__|");
            tg.putString(1, 3, "| |_| | (_| |/ /|  __/| | | (_) |  _| | |  __/ |   ");
            tg.putString(1, 4, " \\____|\\__,_/___|_|   |_|  \\___/|_| |_|_|\\___|_|   ");

            // --- 2. ВЕРСИЯ (Строка 5) ---
            tg.setForegroundColor(TextColor.ANSI.YELLOW);
            tg.putString(18, 5, "(v1.0.0.RELEASE)");

            // --- 3. СТРОКА СОСТОЯНИЯ (Строка 7) ---
            if (isFiltering) {
                tg.setForegroundColor(TextColor.ANSI.CYAN);
                tg.putString(2, 7, "» SEARCH: " + filterText.toUpperCase() + "_");
            } else {
                tg.setForegroundColor(TextColor.ANSI.DEFAULT);
                tg.putString(2, 7, "» Ready: " + allVms.size() + " processes found.");
            }

            // --- 4. СПИСОК ПРОЦЕССОВ (Строка 9+) ---
            int listStartRow = 9;
            int visibleRows = height - listStartRow - 1; // Сколько строк влезает

            for (int i = 0; i < visibleRows; i++) {
                int currentIndex = i + scrollOffset; // 🔥 Индекс с учетом скролла
                if (currentIndex >= displayedVms.size()) break;

                VirtualMachineDescriptor vm = displayedVms.get(currentIndex);
                boolean isSelected = (currentIndex == selectedIndex);

                if (isSelected) {
                    tg.setBackgroundColor(TextColor.ANSI.WHITE);
                    tg.setForegroundColor(TextColor.ANSI.BLACK);
                    String line = String.format("  PID: %-7s |  %-40s", vm.id(), vm.displayName());
                    if (line.length() > width) line = line.substring(0, width - 1);
                    tg.putString(0, listStartRow + i, String.format("%-" + width + "s", line));
                } else {
                    tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
                    tg.setForegroundColor(TextColor.ANSI.CYAN);
                    tg.putString(2, listStartRow + i, "PID: " + String.format("%-7s", vm.id()));
                    tg.setForegroundColor(TextColor.ANSI.DEFAULT);
                    tg.putString(13, listStartRow + i, "|");
                    tg.setForegroundColor(TextColor.ANSI.GREEN);
                    String name = vm.displayName();
                    if (name.length() > width - 17) name = name.substring(0, width - 20) + "...";
                    tg.putString(16, listStartRow + i, name);
                }
            }

            // --- 5. FOOTER ---
            tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
            tg.setForegroundColor(TextColor.ANSI.YELLOW);
            String help = isFiltering ? " [ENTER] Confirm  [ESC] Cancel " : " [/] Find  [R] Refresh  [Q] Quit ";
            tg.putString(0, height - 1, String.format("%" + width + "s", help));

            screen.refresh();

            // --- ОБРАБОТКА ВВОДА ---
            KeyStroke key = screen.readInput();
            if (isFiltering) {
                if (key.getKeyType() == KeyType.Enter) { isFiltering = false; applyFilter(); }
                else if (key.getKeyType() == KeyType.Escape) { isFiltering = false; filterText = ""; applyFilter(); }
                else if (key.getKeyType() == KeyType.Backspace) {
                    if (filterText.length() > 0) { filterText = filterText.substring(0, filterText.length() - 1); applyFilter(); }
                } else if (key.getCharacter() != null) { filterText += key.getCharacter(); applyFilter(); }
                continue;
            }

            if (key.getKeyType() == KeyType.ArrowDown) {
                if (selectedIndex < displayedVms.size() - 1) {
                    selectedIndex++;
                    // 🔥 Если курсор ушел за нижний край, двигаем скролл вниз
                    if (selectedIndex >= scrollOffset + visibleRows) {
                        scrollOffset++;
                    }
                }
            }
            else if (key.getKeyType() == KeyType.ArrowUp) {
                if (selectedIndex > 0) {
                    selectedIndex--;
                    // 🔥 Если курсор ушел за верхний край, двигаем скролл вверх
                    if (selectedIndex < scrollOffset) {
                        scrollOffset--;
                    }
                }
            }
            else if (key.getKeyType() == KeyType.Escape || (key.getCharacter() != null && Character.toLowerCase(key.getCharacter()) == 'q')) return;
            else if (key.getKeyType() == KeyType.Enter) {
                if (!displayedVms.isEmpty()) {
                    VirtualMachineDescriptor selectedVm = displayedVms.get(selectedIndex);
                    new MenuScreen(screen, selectedVm.id(), selectedVm.displayName()).show();
                    refreshList();
                }
            } else if (key.getCharacter() != null) {
                char c = Character.toLowerCase(key.getCharacter());
                if (c == '/') isFiltering = true;
                else if (c == 'r') refreshList();
            }
        }
    }

    private void refreshList() {
        allVms = VirtualMachine.list();
        filterText = "";
        applyFilter();
    }

    private void applyFilter() {
        if (filterText.isEmpty()) {
            displayedVms = new ArrayList<>(allVms);
        } else {
            boolean isNumeric = filterText.matches("\\d+");
            String lowerFilter = filterText.toLowerCase();
            displayedVms = allVms.stream()
                    .filter(vm -> isNumeric ? vm.id().contains(filterText) : vm.displayName().toLowerCase().contains(lowerFilter))
                    .collect(Collectors.toList());
        }
        selectedIndex = 0;
        scrollOffset = 0;
    }
}