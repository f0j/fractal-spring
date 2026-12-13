## fojFractal

Is a web application meant to explore the challenges of rendering complex fractals. Some examples:

![](http://fojfractal.francoisauger.ca/mandelbrot.png)

![](http://fojfractal.francoisauger.ca/julia.png)

## Requirements

Only a Java JDK, version 25. There is nothing else to install: no build tool, no libraries. (Versions 22 to 24 should also work. Older ones cannot run the source code directly.)

To see which version you have, type `java -version` in a terminal. If it is older, you don't have to replace it: download version 25 and use its full path wherever `java`, `javac` or `jar` is written below, e.g. `~/.jdks/azul-25.0.4.1/bin/java`. Or put it first for the current terminal:

- Linux and macOS: `export PATH=~/.jdks/azul-25.0.4.1/bin:$PATH`
- Windows: `set PATH=C:\path\to\the\jdk\bin;%PATH%`

## Running the application

From the root of the project (the directory holding this file):

```
java src/main/java/foj/fractal/jdk/JdkServer.java
```

This compiles the code in memory and starts the server, which takes a few seconds. When you see `Started on http://localhost:8080`, open that address in your browser. Press `Ctrl` + `C` to stop the server.

To use another port, for example 8081:

```
java -Dfractal.port=8081 src/main/java/foj/fractal/jdk/JdkServer.java
```

After changing Java code, restart the server. After changing a page, `main.js` or `main.css` (in `src/main/resources/jdk`), refreshing the browser is enough.

## Running the Application 'the easy way' in Microsoft Windows

Download the source code as `.zip`: https://github.com/f0j/fractal-spring/archive/refs/heads/master.zip

Unzip and note location. Mine looks like: `C:\Users\FOJ\Downloads\fractal-spring-master\fractal-spring-master`

Download Java JDK (version 25) to execute the code. For example, https://www.azul.com/downloads/?version=java-25-lts&os=windows&package=jdk#zulu and download (likely `x86 64-bit`) as `.zip`.

Unzip and note location. Mine looks like: `C:\Users\FOJ\Downloads\zulu25-ca-jdk25-win_x64\zulu25-ca-jdk25-win_x64`

You'll need to start a terminal by pressing `Windows` + `R`, then typing `cmd` and then `Enter`. Then, running two commands:

1) Change directory to the root of the project.
2) Start the local server, with the Java JDK you downloaded.

Mine look like (note the directories above; these will be different for you):

1) `cd C:\Users\FOJ\Downloads\fractal-spring-master\fractal-spring-master`
2) `"C:\Users\FOJ\Downloads\zulu25-ca-jdk25-win_x64\zulu25-ca-jdk25-win_x64\bin\java" src\main\java\foj\fractal\jdk\JdkServer.java`

Your commands must be typed without error or else the application will fail to start.

A prompt may ask you to give the Java JDK permission to access your network. The application itself does not use the internet.

If successful, you should see `[...] Started on http://localhost:8080` in the terminal.

With the server running locally, navigate to http://localhost:8080 in your browser to see the home page. From there, you can generate various complex fractals. A good place to start is the `Mandelbrot Set`.

## Building and running a jar

A jar holds the whole application, pages included, in one small file that runs from any directory. It is only needed to copy the application somewhere else.

From the root of the project, compile the code into `build`, then package it with the pages:

```
javac -d build --source-path src/main/java src/main/java/foj/fractal/jdk/JdkServer.java
jar --create --file fractal.jar --main-class foj.fractal.jdk.JdkServer -C build . -C src/main/resources .
```

The same commands work on Linux, macOS and Windows. To run it:

```
java -jar fractal.jar
```

Or on another port (`-Dfractal.port` goes before `-jar`):

```
java -Dfractal.port=8081 -jar fractal.jar
```

The jar does not change when the code does: run the first two commands again to update it.

## Setting up an IDE

### IntelliJ IDEA

There is no build file to import, so these settings are made once, by hand:

1. `File` > `Open`, and choose the root of the project.
2. If you opened the project before, when it still used Maven: in the `Maven` tool window, right-click the project and unlink it.
3. `File` > `Project Structure` > `Project`: set `SDK` to a JDK 25 (`Download JDK` in the same list can get one), and `Language level` to `SDK default`.
4. In the `Project` tool window, right-click `src/main/java` > `Mark Directory as` > `Sources Root`.
5. Right-click `src/main/resources` > `Mark Directory as` > `Resources Root`.
6. Open `src/main/java/foj/fractal/jdk/JdkServer.java` and click the green arrow next to `main` to run or debug it.

Check that `Working directory` in the run configuration (`Run` > `Edit Configurations`) is the root of the project. Otherwise the application still works, but changes to the pages only show up after a restart. To use another port, add `-Dfractal.port=8081` to the `VM options` there (`Modify options` > `Add VM options`).

IntelliJ IDEA puts its compiled classes in `out`. Git ignores that directory, and the jar does not use it.

### Other IDEs

Any Java IDE works with the same settings: JDK 25, `src/main/java` as source folder, `src/main/resources` as resource folder (or as a second source folder), no libraries, main class `foj.fractal.jdk.JdkServer`, and the root of the project as working directory.

## Using the application

The `generate` button will generate a complex fractal at the default coordinates. 

Generating complex fractals requires a lot of computer resources and may take a while depending on the size of the window and your screen resolution. Note the `Progress` at the bottom left.

The `zoom-in` and `zoom-out` buttons will zoom the image at the center of the current coordinates.

The `center on click` checkbox enables clicking on the image to re-center the coordinates.

To stop the server, open the terminal that is running the application and press `Ctrl` + `C`. Alternatively, the application will also stop if you simply close the terminal.

## Troubleshooting

If the server fails to start with `package foj.fractal.engine does not exist`, the `java` you are using is too old. See `Requirements`.

If the server fails to start with `Address already in use`, another program (or another copy of this one) is using port 8080. Stop it, or pick another port (see `Running the application`), then navigate to http://localhost:8081 instead.

Closing the browser while an image is being generated stops the work. Your computer may stay busy for a few more seconds.

If the source code and Java JDK were downloaded as `zip` files, you can uninstall the application by simply deleting both folders and `zip` files. Nothing else was installed or configured on your machine.