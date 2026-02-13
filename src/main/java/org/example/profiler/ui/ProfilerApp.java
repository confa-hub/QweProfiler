package org.example.profiler.ui;

import com.googlecode.lanterna.screen.Screen;
import com.googlecode.lanterna.screen.TerminalScreen;
import com.googlecode.lanterna.terminal.DefaultTerminalFactory;
import com.googlecode.lanterna.terminal.Terminal;

import java.io.IOException;

public class ProfilerApp {
    public static void main(String[] args) {
        try {
            // Настройка терминала
            Terminal terminal = new DefaultTerminalFactory().createTerminal();
            Screen screen = new TerminalScreen(terminal);
            screen.startScreen();
            screen.setCursorPosition(null); // Скрываем курсор

            // Запускаем экран выбора JVM
            // Логика переходов будет внутри экранов для простоты
            new ProcessSelectorScreen(screen).show();

            screen.stopScreen();
            System.exit(0);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}