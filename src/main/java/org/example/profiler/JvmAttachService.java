package org.example.profiler;


import com.sun.tools.attach.VirtualMachine;

import javax.management.remote.JMXConnector;
import javax.management.remote.JMXConnectorFactory;
import javax.management.remote.JMXServiceURL;

public class JvmAttachService {

    public static JMXConnector attach(String pid) throws Exception {
        VirtualMachine vm = VirtualMachine.attach(pid);

        // Пытаемся получить JMX address
        String address = vm.getAgentProperties()
                .getProperty("com.sun.management.jmxremote.localConnectorAddress");

        // Если JMX агент не запущен — запускаем
        if (address == null) {
            String javaHome = vm.getSystemProperties().getProperty("java.home");
            String agentPath = javaHome + "/lib/management-agent.jar";

            vm.loadAgent(agentPath);

            address = vm.getAgentProperties()
                    .getProperty("com.sun.management.jmxremote.localConnectorAddress");
        }

        JMXServiceURL url = new JMXServiceURL(address);
        return JMXConnectorFactory.connect(url);
    }
}
