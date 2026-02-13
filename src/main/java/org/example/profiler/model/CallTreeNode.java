package org.example.profiler.model;


import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class CallTreeNode {
    private final String className;
    private final String methodName;
    private long totalSamples; // Сколько раз этот метод (и его дети) встретился
    private final List<CallTreeNode> children = new ArrayList<>();

    public CallTreeNode(String className, String methodName) {
        this.className = className;
        this.methodName = methodName;
    }

    public void increment() {
        this.totalSamples++;
    }

    public CallTreeNode getOrCreateChild(String className, String methodName) {
        for (CallTreeNode child : children) {
            if (child.className.equals(className) && child.methodName.equals(methodName)) {
                return child;
            }
        }
        CallTreeNode newChild = new CallTreeNode(className, methodName);
        children.add(newChild);
        return newChild;
    }

    public void sortChildren() {
        // Сортируем детей: сверху самые "тяжелые" методы
        children.sort(Comparator.comparingLong(CallTreeNode::getTotalSamples).reversed());
        for (CallTreeNode child : children) {
            child.sortChildren();
        }
    }

    public String getClassName() { return className; }
    public String getMethodName() { return methodName; }
    public long getTotalSamples() { return totalSamples; }
    public List<CallTreeNode> getChildren() { return children; }

    // В CallTreeNode.java добавь этот метод:
    public void clear() {
        this.totalSamples = 0;
        this.children.clear();
    }
}