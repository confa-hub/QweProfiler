# Используем образ с полным JDK (нам нужен Attach API, поэтому JRE не подходит)
FROM eclipse-temurin:17-jdk

# Рабочая папка внутри контейнера
WORKDIR /app

# Копируем наш собранный JAR из папки build/libs
# Звездочка поможет, если версия в названии файла будет меняться
COPY build/libs/*.jar /app/profiler.jar

# При старте открываем bash, чтобы мы могли вводить команды
CMD ["/bin/bash"]