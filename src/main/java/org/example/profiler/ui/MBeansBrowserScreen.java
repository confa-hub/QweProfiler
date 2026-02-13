package org.example.profiler.ui;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import org.example.profiler.core.JvmConnector;

import javax.management.*;
import javax.management.remote.JMXConnector;
import java.util.*;

public class MBeansBrowserScreen implements ScreenView {

    private final Screen screen;
    private final String pid;

    // 🔥 НОВЫЕ ПОЛЯ ДЛЯ ФИЛЬТРАЦИИ
    private String filterText = "";
    private boolean isFiltering = false; // Режим ввода фильтра

    // Списки для отображения (могут быть отфильтрованы)
    private List<String> displayedDomains = new ArrayList<>();
    private List<ObjectName> displayedBeans = new ArrayList<>();

    // Исходные данные (полные списки)
    private List<String> allDomains = new ArrayList<>();
    private List<ObjectName> allBeansInDomain = new ArrayList<>();

    private enum ViewMode { DOMAINS, BEANS, INSIDE_BEAN } // Переименовал ATTRIBUTES -> INSIDE_BEAN
    private ViewMode currentMode = ViewMode.DOMAINS;

    private List<String> domains = new ArrayList<>();
    private List<ObjectName> beansInDomain = new ArrayList<>();

    // Данные внутри бина
    private List<MBeanAttributeInfo> attributes = new ArrayList<>();
    private List<MBeanOperationInfo> operations = new ArrayList<>();

    private int selectedRow = 0;
    private int scrollOffset = 0;
    private String selectedDomain = null;
    private ObjectName selectedBean = null;

    private String statusMessage = "";

    public MBeansBrowserScreen(Screen screen, String pid) {
        this.screen = screen;
        this.pid = pid;
    }

    @Override
    public void show() throws Exception {
        try (JMXConnector connector = JvmConnector.connect(pid)) {
            MBeanServerConnection mbsc = connector.getMBeanServerConnection();
            loadDomains(mbsc);

            boolean running = true;
            while (running) {
                drawUI(mbsc);
                screen.refresh();

                KeyStroke key = screen.readInput();

                if (key.getKeyType() == KeyType.Escape) {
                    if (currentMode == ViewMode.INSIDE_BEAN) {
                        currentMode = ViewMode.BEANS;
                        statusMessage = "";
                    } else if (currentMode == ViewMode.BEANS) {
                        currentMode = ViewMode.DOMAINS;
                        selectedDomain = null;
                        statusMessage = "";
                    } else {
                        running = false;
                    }
                    selectedRow = 0;
                    scrollOffset = 0;
                }
                else if (key.getKeyType() == KeyType.ArrowDown) {
                    selectedRow++;
                }
                else if (key.getKeyType() == KeyType.ArrowUp) {
                    if (selectedRow > 0) selectedRow--;
                }
                else if (key.getKeyType() == KeyType.Enter) {
                    handleEnter(mbsc);
                }
            }
        } catch (Exception e) {
            new TextViewerScreen(screen, "Connection Error", Collections.singletonList(e.toString())).show();
        }
    }

    private void loadDomains(MBeanServerConnection mbsc) throws Exception {
        domains = Arrays.asList(mbsc.getDomains());
        Collections.sort(domains);
    }

    private void handleEnter(MBeanServerConnection mbsc) throws Exception {
        if (currentMode == ViewMode.DOMAINS) {
            if (selectedRow < domains.size()) {
                selectedDomain = domains.get(selectedRow);
                Set<ObjectName> names = mbsc.queryNames(new ObjectName(selectedDomain + ":*"), null);
                beansInDomain = new ArrayList<>(names);
                beansInDomain.sort(Comparator.comparing(ObjectName::getCanonicalName));

                currentMode = ViewMode.BEANS;
                selectedRow = 0;
                scrollOffset = 0;
            }
        } else if (currentMode == ViewMode.BEANS) {
            if (selectedRow < beansInDomain.size()) {
                selectedBean = beansInDomain.get(selectedRow);

                // 🔥 ЗАГРУЖАЕМ И АТРИБУТЫ, И ОПЕРАЦИИ
                MBeanInfo info = mbsc.getMBeanInfo(selectedBean);

                attributes = new ArrayList<>(Arrays.asList(info.getAttributes()));
                attributes.sort(Comparator.comparing(MBeanFeatureInfo::getName));

                operations = new ArrayList<>();
                for (MBeanOperationInfo op : info.getOperations()) {
                    // Фильтруем геттеры/сеттеры, которые дублируют атрибуты (обычно JMX сам их разделяет, но на всякий случай)
                    // Для простоты берем всё
                    operations.add(op);
                }
                operations.sort(Comparator.comparing(MBeanFeatureInfo::getName));

                currentMode = ViewMode.INSIDE_BEAN;
                selectedRow = 0;
                scrollOffset = 0;
            }
        } else if (currentMode == ViewMode.INSIDE_BEAN) {
            // МЫ ВНУТРИ БИНА. Нужно понять, что выбрано: атрибут или операция
            if (selectedRow < attributes.size()) {
                // Это АТРИБУТ -> Редактируем
                MBeanAttributeInfo attr = attributes.get(selectedRow);
                if (attr.isWritable()) {
                    editAttribute(mbsc, attr);
                } else {
                    statusMessage = "Attribute is Read-Only!";
                }
            } else {
                // Это ОПЕРАЦИЯ -> Выполняем
                int opIndex = selectedRow - attributes.size();
                if (opIndex < operations.size()) {
                    MBeanOperationInfo op = operations.get(opIndex);
                    invokeOperation(mbsc, op);
                }
            }
        }
    }

    private void invokeOperation(MBeanServerConnection mbsc, MBeanOperationInfo op) {
        // Пока поддерживаем только методы БЕЗ параметров (как reset)
        if (op.getSignature().length > 0) {
            statusMessage = "Methods with params not supported yet in UI.";
            return;
        }

        try {
            // Вызываем метод (пустые массивы аргументов)
            Object result = mbsc.invoke(selectedBean, op.getName(), new Object[]{}, new String[]{});

            if (!"void".equals(op.getReturnType())) {
                statusMessage = "Invoked! Result: " + result;
            } else {
                statusMessage = "Invoked successfully (void).";
            }
        } catch (Exception e) {
            statusMessage = "Error invoking: " + e.getMessage();
        }
    }

    private void editAttribute(MBeanServerConnection mbsc, MBeanAttributeInfo attr) throws Exception {
        Object currentValue = null;
        try {
            currentValue = mbsc.getAttribute(selectedBean, attr.getName());
        } catch (Exception e) {
            currentValue = "Error";
        }

        String input = InputWindow.show(screen,
                "Edit: " + attr.getName() + " (" + attr.getType() + ")",
                "Current: " + currentValue);

        if (input != null && !input.isEmpty()) {
            try {
                Object newValue = parseValue(attr.getType(), input);
                mbsc.setAttribute(selectedBean, new Attribute(attr.getName(), newValue));
                statusMessage = "Success! Value updated.";
            } catch (Exception e) {
                statusMessage = "Error: " + e.getMessage();
            }
        }
    }

    private Object parseValue(String type, String input) {
        return switch (type) {
            case "int", "java.lang.Integer" -> Integer.parseInt(input);
            case "long", "java.lang.Long" -> Long.parseLong(input);
            case "boolean", "java.lang.Boolean" -> Boolean.parseBoolean(input);
            case "double", "java.lang.Double" -> Double.parseDouble(input);
            case "java.lang.String" -> input;
            default -> throw new IllegalArgumentException("Unsupported type: " + type);
        };
    }

    private void drawUI(MBeanServerConnection mbsc) {
        screen.clear();
        TextGraphics tg = screen.newTextGraphics();
        int h = screen.getTerminalSize().getRows();

        String path = "Domains";
        if (selectedDomain != null) path += " > " + selectedDomain;
        if (selectedBean != null && currentMode == ViewMode.INSIDE_BEAN) path += " > " + selectedBean.getKeyProperty("type");

        tg.setBackgroundColor(TextColor.ANSI.BLUE);
        tg.setForegroundColor(TextColor.ANSI.WHITE);
        tg.putString(0, 0, String.format("%-100s", " JMX Browser: " + path));
        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);

        int listSize = getListSize();
        if (selectedRow >= listSize) selectedRow = Math.max(0, listSize - 1);
        if (scrollOffset > selectedRow) scrollOffset = selectedRow;

        int visibleRows = h - 3;

        for (int i = 0; i < visibleRows; i++) {
            int idx = scrollOffset + i;
            if (idx >= listSize) break;

            boolean isSelected = (idx == selectedRow);
            if (isSelected) {
                tg.setBackgroundColor(TextColor.ANSI.WHITE);
                tg.setForegroundColor(TextColor.ANSI.BLACK);
            } else {
                tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
                tg.setForegroundColor(TextColor.ANSI.GREEN);
            }

            String line = "";
            if (currentMode == ViewMode.DOMAINS) {
                line = " [+] " + domains.get(idx);
            } else if (currentMode == ViewMode.BEANS) {
                line = " [Bean] " + beansInDomain.get(idx).getCanonicalName();
            } else if (currentMode == ViewMode.INSIDE_BEAN) {
                // Рисуем смешанный список: Сначала атрибуты, потом операции
                if (idx < attributes.size()) {
                    // Атрибут
                    MBeanAttributeInfo attr = attributes.get(idx);
                    line = formatAttributeRow(mbsc, attr, isSelected);
                } else {
                    // Операция
                    int opIdx = idx - attributes.size();
                    MBeanOperationInfo op = operations.get(opIdx);
                    // Красим операции иначе для наглядности
                    if (!isSelected) tg.setForegroundColor(TextColor.ANSI.CYAN);
                    line = " [Op] " + op.getName() + "() : " + op.getReturnType();
                }
            }

            if (line.length() > screen.getTerminalSize().getColumns()) {
                line = line.substring(0, screen.getTerminalSize().getColumns() - 1);
            }
            tg.putString(0, i + 1, line);
        }

        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
        tg.setForegroundColor(TextColor.ANSI.YELLOW);
        tg.putString(0, h - 1, statusMessage.isEmpty() ? "[Enter] Select/Execute  [Esc] Back" : statusMessage);
    }

    private int getListSize() {
        return switch (currentMode) {
            case DOMAINS -> domains.size();
            case BEANS -> beansInDomain.size();
            case INSIDE_BEAN -> attributes.size() + operations.size(); // 🔥 Сумма списков
        };
    }

    private String formatAttributeRow(MBeanServerConnection mbsc, MBeanAttributeInfo attr, boolean isSelected) {
        String valStr = "...";
        if (isSelected) {
            try {
                Object val = mbsc.getAttribute(selectedBean, attr.getName());
                valStr = String.valueOf(val);
            } catch (Exception e) {
                valStr = "<Err>";
            }
        }
        String rw = attr.isWritable() ? "[RW]" : "[RO]";
        return String.format(" %s %-20s = %s", rw, attr.getName(), valStr);
    }
}