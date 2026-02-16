package org.example.profiler.ui.screen;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import org.example.profiler.core.JvmConnector;
import org.example.profiler.ui.InputWindow;
import org.example.profiler.ui.ScreenView;

import javax.management.*;
import javax.management.remote.JMXConnector;
import java.util.*;

public class MBeansBrowserScreen implements ScreenView {

    private final Screen screen;
    private final String pid;

    private String filterText = "";
    private boolean isFiltering = false;

    private List<String> allDomains = new ArrayList<>();
    private List<String> displayedDomains = new ArrayList<>();

    private List<ObjectName> allBeansInDomain = new ArrayList<>();
    private List<ObjectName> displayedBeans = new ArrayList<>();

    private List<MBeanAttributeInfo> attributes = new ArrayList<>();
    private List<MBeanOperationInfo> operations = new ArrayList<>();

    private enum ViewMode { DOMAINS, BEANS, INSIDE_BEAN }
    private ViewMode currentMode = ViewMode.DOMAINS;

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
                statusMessage = ""; // Сбрасываем статус при любом нажатии (кроме ошибок)

                if (isFiltering) {
                    handleFilterInput(key);
                    continue;
                }

                if (key.getKeyType() == KeyType.Escape) {
                    if (currentMode == ViewMode.INSIDE_BEAN) {
                        currentMode = ViewMode.BEANS;
                        selectedBean = null;
                    } else if (currentMode == ViewMode.BEANS) {
                        currentMode = ViewMode.DOMAINS;
                        selectedDomain = null;
                    } else {
                        running = false;
                    }
                    filterText = "";
                    applyFilter();
                    selectedRow = 0;
                    scrollOffset = 0;
                }
                else if (key.getCharacter() != null && key.getCharacter() == '/') {
                    isFiltering = true;
                    statusMessage = "Type to filter...";
                }
                else if (key.getKeyType() == KeyType.ArrowDown) {
                    if (selectedRow < getListSize() - 1) selectedRow++;
                }
                else if (key.getKeyType() == KeyType.ArrowUp) {
                    if (selectedRow > 0) selectedRow--;
                }
                else if (key.getKeyType() == KeyType.Enter) {
                    handleEnter(mbsc);
                }
            }
        } catch (Exception e) {
            screen.clear();
            screen.newTextGraphics().putString(2, 2, "Error: " + e.getMessage());
            screen.refresh();
            Thread.sleep(2000);
        }
    }

    private void handleFilterInput(KeyStroke key) {
        if (key.getKeyType() == KeyType.Enter || key.getKeyType() == KeyType.Escape) {
            isFiltering = false;
        } else if (key.getKeyType() == KeyType.Backspace) {
            if (filterText.length() > 0) filterText = filterText.substring(0, filterText.length() - 1);
        } else if (key.getCharacter() != null) {
            filterText += key.getCharacter();
        }
        applyFilter();
    }

    private void loadDomains(MBeanServerConnection mbsc) throws Exception {
        allDomains = new ArrayList<>(Arrays.asList(mbsc.getDomains()));
        Collections.sort(allDomains);
        applyFilter();
    }

    private void applyFilter() {
        String f = filterText.toLowerCase();

        if (currentMode == ViewMode.DOMAINS) {
            displayedDomains = new ArrayList<>();
            for (String d : allDomains) {
                if (d.toLowerCase().contains(f)) displayedDomains.add(d);
            }
        } else if (currentMode == ViewMode.BEANS) {
            displayedBeans = new ArrayList<>();
            for (ObjectName b : allBeansInDomain) {
                if (b.getCanonicalName().toLowerCase().contains(f)) displayedBeans.add(b);
            }
        }

        selectedRow = 0;
        scrollOffset = 0;
    }

    private void handleEnter(MBeanServerConnection mbsc) {
        try {
            if (currentMode == ViewMode.DOMAINS) {
                if (!displayedDomains.isEmpty() && selectedRow < displayedDomains.size()) {
                    selectedDomain = displayedDomains.get(selectedRow);

                    // Загружаем бины для выбранного домена
                    Set<ObjectName> names = mbsc.queryNames(new ObjectName(selectedDomain + ":*"), null);
                    allBeansInDomain = new ArrayList<>(names);
                    allBeansInDomain.sort(Comparator.comparing(ObjectName::getCanonicalName));

                    currentMode = ViewMode.BEANS;
                    filterText = "";
                    applyFilter();
                }
            }
            else if (currentMode == ViewMode.BEANS) {
                if (!displayedBeans.isEmpty() && selectedRow < displayedBeans.size()) {
                    selectedBean = displayedBeans.get(selectedRow);

                    // Загружаем атрибуты и методы бина
                    MBeanInfo info = mbsc.getMBeanInfo(selectedBean);

                    attributes = new ArrayList<>(Arrays.asList(info.getAttributes()));
                    attributes.sort(Comparator.comparing(MBeanFeatureInfo::getName));

                    operations = new ArrayList<>(Arrays.asList(info.getOperations()));
                    operations.sort(Comparator.comparing(MBeanFeatureInfo::getName));

                    currentMode = ViewMode.INSIDE_BEAN;
                    selectedRow = 0;
                    scrollOffset = 0;
                }
            }
            else if (currentMode == ViewMode.INSIDE_BEAN) {
                // Если нажали на атрибут
                if (selectedRow < attributes.size()) {
                    // TODO: Вызов окна редактирования атрибута (пока просто читаем)
                    if (selectedRow < attributes.size()) {
                        MBeanAttributeInfo attr = attributes.get(selectedRow);
                        if (attr.isWritable()) {
                            editAttribute(mbsc, attr);
                        } else {
                            statusMessage = "Attribute is Read-Only.";
                        }
                    }
                }
                // Если нажали на операцию (метод)
                else {
                    int opIdx = selectedRow - attributes.size();
                    if (opIdx < operations.size()) {
                        MBeanOperationInfo op = operations.get(opIdx);
                        if (op.getSignature().length == 0) {
                            mbsc.invoke(selectedBean, op.getName(), new Object[0], new String[0]);
                            statusMessage = "Method " + op.getName() + "() invoked successfully!";
                        } else {
                            statusMessage = "Methods with parameters are not supported yet.";
                        }
                    }
                }
            }
        } catch (Exception e) {
            statusMessage = "Error: " + e.getMessage();
        }
    }

    private void drawUI(MBeanServerConnection mbsc) {
        screen.clear();
        TextGraphics tg = screen.newTextGraphics();
        int width = screen.getTerminalSize().getColumns();
        int height = screen.getTerminalSize().getRows();

        // --- HEADER ---
        tg.setBackgroundColor(TextColor.ANSI.BLUE);
        tg.setForegroundColor(TextColor.ANSI.WHITE);

        String path = "Domains";
        if (currentMode == ViewMode.BEANS || currentMode == ViewMode.INSIDE_BEAN) path += " > " + selectedDomain;
        if (currentMode == ViewMode.INSIDE_BEAN) path += " > " + selectedBean.getKeyProperty("type");

        String filterDisplay = isFiltering || !filterText.isEmpty() ? " [SEARCH: " + filterText + "_]" : "";
        tg.putString(0, 0, String.format("%-" + width + "s", " JMX Browser: " + path + filterDisplay));
        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);

        // --- LIST VIEW ---
        int listSize = getListSize();
        int visibleRows = height - 3;

        // Корректировка скролла
        if (selectedRow >= scrollOffset + visibleRows) scrollOffset = selectedRow - visibleRows + 1;
        if (selectedRow < scrollOffset) scrollOffset = selectedRow;

        if (listSize == 0) {
            tg.setForegroundColor(TextColor.ANSI.RED);
            tg.putString(2, 2, "No items found.");
        }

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
                line = " [+] " + displayedDomains.get(idx);
            } else if (currentMode == ViewMode.BEANS) {
                line = " [Bean] " + displayedBeans.get(idx).getCanonicalName();
            } else if (currentMode == ViewMode.INSIDE_BEAN) {
                if (idx < attributes.size()) {
                    line = formatAttributeRow(mbsc, attributes.get(idx), isSelected);
                } else {
                    if (!isSelected) tg.setForegroundColor(TextColor.ANSI.CYAN);
                    MBeanOperationInfo op = operations.get(idx - attributes.size());
                    line = " [Method] " + op.getName() + "() : " + op.getReturnType();
                }
            }

            if (line.length() > width) line = line.substring(0, width - 1);
            tg.putString(0, i + 1, String.format("%-" + width + "s", line));
        }

        // --- FOOTER ---
        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
        if (!statusMessage.isEmpty()) {
            tg.setForegroundColor(TextColor.ANSI.BLUE);
            tg.putString(0, height - 1, String.format("%-" + width + "s", " " + statusMessage));
        } else {
            tg.setForegroundColor(TextColor.ANSI.YELLOW);
            String help = isFiltering ? " [Enter] Apply Search  [Esc] Cancel " : " [/] Search  [Enter] Enter/Invoke  [Esc] Back ";
            tg.putString(0, height - 1, String.format("%-" + width + "s", help));
        }
    }

    private int getListSize() {
        return switch (currentMode) {
            case DOMAINS -> displayedDomains.size();
            case BEANS -> displayedBeans.size();
            case INSIDE_BEAN -> attributes.size() + operations.size();
        };
    }
    private void editAttribute(MBeanServerConnection mbsc, MBeanAttributeInfo attr) {
        try {
            // Получаем текущее значение
            Object currentValue = mbsc.getAttribute(selectedBean, attr.getName());

            // Вызываем твое всплывающее окно
            String input = InputWindow.show(screen,
                    "Edit: " + attr.getName() + " (" + attr.getType() + ")",
                    "Current: " + currentValue);

            // Если пользователь ввел данные и нажал Enter
            if (input != null && !input.isEmpty()) {
                Object newValue = parseValue(attr.getType(), input);
                mbsc.setAttribute(selectedBean, new Attribute(attr.getName(), newValue));
                statusMessage = "Success! Value updated to: " + newValue;
            }
        } catch (Exception e) {
            statusMessage = "Error updating: " + e.getMessage();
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
    private String formatAttributeRow(MBeanServerConnection mbsc, MBeanAttributeInfo attr, boolean isSelected) {
        String valStr = "...";
        try {
            Object val = mbsc.getAttribute(selectedBean, attr.getName());
            valStr = val != null ? val.toString() : "null";
        } catch (Exception e) {
            valStr = "<error>";
        }

        String rw = attr.isWritable() ? "[RW]" : "[R ]";
        return String.format(" %s %-25s = %s", rw, attr.getName(), valStr);
    }
}