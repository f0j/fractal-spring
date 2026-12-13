## fojFractal

Is a web application meant to explore the challenges of rendering complex fractals. Some examples:

![](http://fojfractal.francoisauger.ca/mandelbrot.png)

![](http://fojfractal.francoisauger.ca/julia.png)

## Running the Application 'the easy way' in Microsoft Windows

Download the source code as `.zip`: https://github.com/f0j/fractal-spring/archive/refs/heads/master.zip

Unzip and note location. Mine looks like: `C:\Users\FOJ\Downloads\fractal-spring-master\fractal-spring-master`

Download Java JDK to build and execute the code. For example, https://www.azul.com/downloads/?version=java-21-lts&os=windows&package=jdk#zulu and download (likely `x86 64-bit`) as `.zip`.

Unzip and note location. Mine looks like: `C:\Users\FOJ\Downloads\zulu21-ca-jdk21-win_x64\zulu21-ca-jdk21-win_x64`

You'll need to start a terminal by pressing `Windows` + `R`, then typing `cmd` and then `Enter`. Then, running four commands:

1) Change directory to the root of the project.
2) Temporarily set an environment variable so the application knows where to find the Java JDK. This variable will reset once you close the terminal.
3) Build the application.
4) Start the local server.

Mine look like (note the directories above; these will be different for you):

1) `cd C:\Users\FOJ\Downloads\fractal-spring-master\fractal-spring-master`
2) `set JAVA_HOME=C:\Users\FOJ\Downloads\zulu21-ca-jdk21-win_x64\zulu21-ca-jdk21-win_x64`
3) `mvnw.cmd package`
4) `"%JAVA_HOME%\bin\java" -jar target\fractal-0.0.1-SNAPSHOT.jar`

Your commands must be typed without error or else the application will fail to start.

A prompt may ask you to give the Java JDK permission to access your network. Building requires the internet the first time, to download the build tool (Maven). Running does not.

If successful, you should see `[...] Started on http://localhost:8080` in the terminal.

With the server running locally, navigate to http://localhost:8080 in your browser to see the home page. From there, you can generate various complex fractals. A good place to start is the `Mandelbrot Set`.

## Using the application

The `generate` button will generate a complex fractal at the default coordinates. 

Generating complex fractals requires a lot of computer resources and may take a while depending on the size of the window and your screen resolution. Note the `Progress` at the bottom left.

The `zoom-in` and `zoom-out` buttons will zoom the image at the center of the current coordinates.

The `center on click` checkbox enables clicking on the image to re-center the coordinates.

To stop the server, open the terminal that is running the application and press `Ctrl` + `C`. Alternatively, the application will also stop if you simply close the terminal.

## Troubleshooting

If the server fails to start with `Address already in use`, another program (or another copy of this one) is using port 8080. Stop it, or pick another port by adding `-Dfractal.port=8081` before `-jar`, then navigate to http://localhost:8081 instead.

Closing the browser while an image is being generated stops the work. Your computer may stay busy for a few more seconds.

If the source code and Java JDK were downloaded as `zip` files, you can uninstall the application by simply deleting both folders and `zip` files. Nothing else was installed or configured on your machine.