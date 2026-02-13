package org.example.profiler.ui;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import com.sun.tools.attach.VirtualMachine;
import com.sun.tools.attach.VirtualMachineDescriptor;

import java.util.List;

public class ProcessSelectorScreen {

    private final Screen screen;
    private List<VirtualMachineDescriptor> vms;
    private int selectedIndex = 0;

    public ProcessSelectorScreen(Screen screen) {
        this.screen = screen;
    }

    public void show() throws Exception {
        // Загружаем список процессов
        vms = VirtualMachine.list();

        while (true) {
            screen.clear();
            TextGraphics tg = screen.newTextGraphics();
            tg.putString(1, 1, "Java Profiler - Select PID (Arrows to move, Enter to select, Q to quit)");

            for (int i = 0; i < vms.size(); i++) {
                String line = String.format("%-6s %s", vms.get(i).id(), vms.get(i).displayName());

                if (i == selectedIndex) {
                    tg.setBackgroundColor(TextColor.ANSI.BLUE);
                    tg.setForegroundColor(TextColor.ANSI.WHITE);
                } else {
                    tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
                    tg.setForegroundColor(TextColor.ANSI.GREEN);
                }
                tg.putString(1, 3 + i, line);
            }

            screen.refresh();

            KeyStroke key = screen.readInput(); // Блокирующее ожидание ввода

            if (key.getKeyType() == KeyType.ArrowDown && selectedIndex < vms.size() - 1) {
                selectedIndex++;
            } else if (key.getKeyType() == KeyType.ArrowUp && selectedIndex > 0) {
                selectedIndex--;
            } else if (key.getKeyType() == KeyType.Escape || (key.getCharacter() != null && key.getCharacter() == 'q')) {
                return; // Выход
            } else if (key.getKeyType() == KeyType.Enter) {
                VirtualMachineDescriptor selectedVm = vms.get(selectedIndex);
                // Переходим на экран дашборда
                // Переходим в ГЛАВНОЕ МЕНЮ
                new MenuScreen(screen, selectedVm.id(), selectedVm.displayName()).show();
                // Когда вернемся из дашборда, обновим список процессов
                vms = VirtualMachine.list();
                selectedIndex = 0;
            }
        }
    }
}