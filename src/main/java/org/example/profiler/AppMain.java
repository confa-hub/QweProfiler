//package org.example.profiler;
//
//import com.googlecode.lanterna.TextColor;
//import com.googlecode.lanterna.graphics.TextGraphics;
//import com.googlecode.lanterna.input.KeyStroke;
//import com.googlecode.lanterna.input.KeyType;
//import com.googlecode.lanterna.screen.Screen;
//import com.googlecode.lanterna.terminal.DefaultTerminalFactory;
//import com.googlecode.lanterna.terminal.Terminal;
//import com.sun.tools.attach.VirtualMachine;
//import com.sun.tools.attach.VirtualMachineDescriptor;
//
//import java.util.List;
//
//public class AppMain {
//    public static void main(String[] args) throws Exception {
//        Terminal terminal = new DefaultTerminalFactory().createTerminal();
//        Screen screen = new com.googlecode.lanterna.screen.TerminalScreen(terminal);
//        screen.startScreen();
//
//        List<VirtualMachineDescriptor> vms = VirtualMachine.list();
//        List<String> jvmStrings = vms.stream()
//                .map(vm -> vm.id() + "  " + vm.displayName())
//                .toList();
//
//        int selectedIndex = 0;
//
//        while (true) {
//            screen.clear();
//            TextGraphics tg = screen.newTextGraphics();
//
//            tg.putString(2, 1, "QweProfiler - JVM Selector");
//
//            // Рисуем список с подсветкой выбранного
//            for (int i = 0; i < jvmStrings.size(); i++) {
//                if (i == selectedIndex) {
//                    tg.setBackgroundColor(TextColor.ANSI.BLUE);
//                    tg.setForegroundColor(TextColor.ANSI.YELLOW);
//                    tg.putString(2, 3 + i, jvmStrings.get(i));
//                    tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
//                    tg.setForegroundColor(TextColor.ANSI.GREEN);
//                } else {
//                    tg.setForegroundColor(TextColor.ANSI.GREEN_BRIGHT);
//                    tg.putString(2, 3 + i, jvmStrings.get(i));
//                }
//            }
//
//            screen.refresh();
//
//            KeyStroke key = screen.readInput(); // ждем нажатия
//            if (key == null) continue;
//
//            if (key.getKeyType() == KeyType.ArrowUp) {
//                if (selectedIndex > 0) selectedIndex--;
//            } else if (key.getKeyType() == KeyType.ArrowDown) {
//                if (selectedIndex < jvmStrings.size() - 1) selectedIndex++;
//            } else if (key.getKeyType() == KeyType.Enter) {
//                String pid = vms.get(selectedIndex).id();
//                String displayName = vms.get(selectedIndex).displayName();
//
//                // Переходим к Metadata Screen
//                MetadataScreen metadataScreen = new MetadataScreen(pid, displayName, screen);
//                metadataScreen.run(); // запускаем отдельный цикл для метрик
//                break; // выходим из Selector
//            } else if (key.getCharacter() != null && key.getCharacter() == 'q') {
//                break;
//            }
//        }
//
//        screen.stopScreen();
//    }
//}
