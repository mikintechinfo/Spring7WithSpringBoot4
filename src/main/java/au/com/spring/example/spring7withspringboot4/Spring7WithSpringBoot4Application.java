package au.com.spring.example.spring7withspringboot4;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.lang.annotation.Annotation;


@SpringBootApplication
public class Spring7WithSpringBoot4Application {

    public static void main(String[] args) {


/*        DevTools initializes its restart mechanism.
                It needs your application classes to run under a special restart class loader.
        DevTools invokes main() again.
                Thread: restartedMain
        This time, your application starts using the restart class loader.
        This allows DevTools to reload your application classes efficiently when you modify and compile them later.
        The implementation includes classes such as RestartApplicationListener, Restarter, and RestartLauncher*/
        /* to disable this we can disable restarrt mechanism using
        -Dspring.devtools.restart.enabled=false */


        System.out.println("Current thread: " + Thread.currentThread().getName());
        System.out.println("List of annotations Start");
        for (Annotation annotation : Spring7WithSpringBoot4Application.class.getAnnotations()) {
            System.out.println(annotation.annotationType().getName());
        }
        System.out.println("List of annotations end");
        SpringApplication.run(Spring7WithSpringBoot4Application.class, args);
        System.out.println("so this should not print twice as application already running in restartedMain thread");
    }


}
