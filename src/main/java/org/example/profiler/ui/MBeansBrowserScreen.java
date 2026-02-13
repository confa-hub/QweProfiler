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

                // 1. ОБРАБОТКА ВВОДА ФИЛЬТРА
                if (isFiltering) {
                    if (key.getKeyType() == KeyType.Enter) {
                        isFiltering = false; // Применить фильтр и выйти из режима ввода
                        applyFilter();
                    } else if (key.getKeyType() == KeyType.Escape) {
                        isFiltering = false; // Отмена
                        filterText = "";
                        applyFilter();
                    } else if (key.getKeyType() == KeyType.Backspace) {
                        if (filterText.length() > 0) {
                            filterText = filterText.substring(0, filterText.length() - 1);
                            applyFilter(); // Живой поиск
                        }
                    } else if (key.getCharacter() != null) {
                        filterText += key.getCharacter();
                        applyFilter(); // Живой поиск
                    }
                    continue; // Пропускаем остальную логику навигации
                }

                // 2. ОБЫЧНАЯ НАВИГАЦИЯ
                if (key.getKeyType() == KeyType.Escape) {
                    if (currentMode == ViewMode.INSIDE_BEAN) {
                        currentMode = ViewMode.BEANS;
                        statusMessage = "";
                    } else if (currentMode == ViewMode.BEANS) {
                        currentMode = ViewMode.DOMAINS;
                        selectedDomain = null;
                        statusMessage = "";
                        // Сбрасываем фильтр при выходе на уровень вверх
                        filterText = "";
                        applyFilter();
                    } else {
                        running = false;
                    }
                    selectedRow = 0;
                    scrollOffset = 0;
                }
                // 🔥 ВКЛЮЧЕНИЕ ФИЛЬТРА ПО [/]
                else if (key.getCharacter() != null && key.getCharacter() == '/') {
                    isFiltering = true;
                    statusMessage = "Type to filter...";
                }
                // ... ArrowUp / Down / Enter остаются как были ...
                else if (key.getKeyType() == KeyType.ArrowDown) {
                    selectedRow++;
                } else if (key.getKeyType() == KeyType.ArrowUp) {
                    if (selectedRow > 0) selectedRow--;
                } else if (key.getKeyType() == KeyType.Enter) {
                    handleEnter(mbsc);
                }
            }
        } catch (Exception e) { /* ... */ }
    }
    private void loadDomains(MBeanServerConnection mbsc) throws Exception {
        allDomains = Arrays.asList(mbsc.getDomains());
        Collections.sort(allDomains);
        applyFilter(); // Инициализируем отображаемый список
    }

    private void applyFilter() {
        if (currentMode == ViewMode.DOMAINS) {
            if (filterText.isEmpty()) {
                displayedDomains = new ArrayList<>(allDomains);
            } else {
                displayedDomains = new ArrayList<>();
                for (String d : allDomains) {
                    if (d.toLowerCase().contains(filterText.toLowerCase())) {
                        displayedDomains.add(d);
                    }
                }
            }
        } else if (currentMode == ViewMode.BEANS) {
            if (filterText.isEmpty()) {
                displayedBeans = new ArrayList<>(allBeansInDomain);
            } else {
                displayedBeans = new ArrayList<>();
                for (ObjectName b : allBeansInDomain) {
                    if (b.getCanonicalName().toLowerCase().contains(filterText.toLowerCase())) {
                        displayedBeans.add(b);
                    }
                }
            }
        }
        // Сброс курсора, чтобы не выйти за границы
        selectedRow = 0;
        scrollOffset = 0;
    }

    private void handleEnter(MBeanServerConnection mbsc) throws Exception {
        if (currentMode == ViewMode.DOMAINS) {
            if (selectedRow < displayedDomains.size()) {
                selectedDomain = displayedDomains.get(selectedRow); // Берем из отфильтрованного

                Set<ObjectName> names = mbsc.queryNames(new ObjectName(selectedDomain + ":*"), null);
                allBeansInDomain = new ArrayList<>(names);
                allBeansInDomain.sort(Comparator.comparing(ObjectName::getCanonicalName));

                // Сбрасываем фильтр при входе в домен
                filterText = "";
                applyFilter();

                currentMode = ViewMode.BEANS;
            }
        } else if (currentMode == ViewMode.BEANS) {
            if (selectedRow < displayedBeans.size()) {
                selectedBean = displayedBeans.get(selectedRow); // Берем из отфильтрованного
                // ... загрузка атрибутов/операций (код тот же) ...
                MBeanInfo info = mbsc.getMBeanInfo(selectedBean);
                attributes = new ArrayList<>(Arrays.asList(info.getAttributes()));
                // ... сортировка ...
                operations = new ArrayList<>();
                for(MBeanOperationInfo op : info.getOperations()) operations.add(op);
                // ...

                currentMode = ViewMode.INSIDE_BEAN;
                selectedRow = 0;
                scrollOffset = 0;
            }
        }
        // ... INSIDE_BEAN логика та же ...
        else if (currentMode == ViewMode.INSIDE_BEAN) {
            // ... editAttribute / invokeOperation ...
            // (скопируй логику из прошлого ответа)
            if (selectedRow < attributes.size()) {
                MBeanAttributeInfo attr = attributes.get(selectedRow);
                if (attr.isWritable()) editAttribute(mbsc, attr);
            } else {
                int opIndex = selectedRow - attributes.size();
                if (opIndex < operations.size()) invokeOperation(mbsc, operations.get(opIndex));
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
        // ... очистка экрана и Header ...
        screen.clear();
        TextGraphics tg = screen.newTextGraphics();
        int h = screen.getTerminalSize().getRows();

        // Рисуем заголовок
        String path = "Domains";
        if (selectedDomain != null) path += " > " + selectedDomain;
        if (selectedBean != null && currentMode == ViewMode.INSIDE_BEAN) path += " > " + selectedBean.getKeyProperty("type");

        tg.setBackgroundColor(TextColor.ANSI.BLUE);
        tg.setForegroundColor(TextColor.ANSI.WHITE);

        // 🔥 Отображаем фильтр в заголовке, если он есть
        String filterDisplay = filterText.isEmpty() ? "" : " [Filter: " + filterText + "]";
        tg.putString(0, 0, String.format("%-100s", " JMX Browser: " + path + filterDisplay));

        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);

        int listSize = getListSize();
        // ... логика скролла та же ...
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
                line = " [+] " + displayedDomains.get(idx); // ИСПОЛЬЗУЕМ DISPLAYED
            } else if (currentMode == ViewMode.BEANS) {
                line = " [Bean] " + displayedBeans.get(idx).getCanonicalName(); // ИСПОЛЬЗУЕМ DISPLAYED
            } else if (currentMode == ViewMode.INSIDE_BEAN) {
                // ... отрисовка атрибутов/операций та же ...
                if (idx < attributes.size()) {
                    line = formatAttributeRow(mbsc, attributes.get(idx), isSelected);
                } else {
                    int opIdx = idx - attributes.size();
                    MBeanOperationInfo op = operations.get(opIdx);
                    if (!isSelected) tg.setForegroundColor(TextColor.ANSI.CYAN);
                    line = " [Op] " + op.getName() + "() : " + op.getReturnType();
                }
            }

            // ... обрезка строки и вывод ...
            if (line.length() > screen.getTerminalSize().getColumns()) {
                line = line.substring(0, screen.getTerminalSize().getColumns() - 1);
            }
            tg.putString(0, i + 1, line);
        }

        // Footer
        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
        tg.setForegroundColor(TextColor.ANSI.YELLOW);

        String help = isFiltering ? "[Enter] Apply  [Esc] Cancel" : "[/] Filter  [Enter] Select  [Esc] Back";
        tg.putString(0, h - 1, statusMessage.isEmpty() ? help : statusMessage);
    }

    private int getListSize() {
        return switch (currentMode) {
            case DOMAINS -> displayedDomains.size();
            case BEANS -> displayedBeans.size();
            case INSIDE_BEAN -> attributes.size() + operations.size();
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