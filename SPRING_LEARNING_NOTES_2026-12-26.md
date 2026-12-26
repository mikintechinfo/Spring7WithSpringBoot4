# Spring and Java Learning Notes

**Study session:** 26 December 2026  
**Learning setup:** IntelliJ IDEA on macOS, Oracle JDK 27.0.1.1, Maven, Spring Boot 4.2.1, Spring Framework 7.1.1  
**Goal:** Understand Spring from basic usage through Java/JVM and Spring internals, while comparing Spring 6 / Boot 3 books with Spring 7 / Boot 4 experiments.

> **Central principle:** An annotation is metadata, an object is a Java instance, a Spring bean is an object managed by a Spring container, and bean scope controls sharing, not thread safety.

## 1. Class, object, instance, and bean

| Term | Meaning | Example |
|---|---|---|
| Class | Definition of fields and methods | `PaymentServiceImpl` |
| Object | An instance created from a class | `new PaymentServiceImpl()` |
| Instance | Usually another word for object | An instance of `PaymentServiceImpl` |
| Spring bean | Object managed by a Spring container | A `@Service` discovered by component scanning |

```java
@Service
class PaymentServiceImpl { }

// These are ordinary Java objects, NOT automatically Spring beans:
PaymentServiceImpl a = new PaymentServiceImpl();
PaymentServiceImpl b = new PaymentServiceImpl();
```

If Spring also created its one default singleton bean, there are **three objects**, but only **one Spring-managed bean**. A singleton is **one instance per bean definition per container**, not necessarily one instance per Java class. Two separate `@Bean` definitions may each produce an instance of the same class.

## 2. Bean scopes and how many objects Spring creates

| Scope | Sharing rule | Example |
|---|---|---|
| `singleton` (default) | One instance per bean definition per container | Two controllers inject the same `PaymentServiceImpl` |
| `prototype` | New instance on each request *to the container* | Two singleton controllers injected once can each hold a different prototype |
| `request` | One target instance per HTTP request | Different HTTP requests get different service targets |
| `session` | One target instance per HTTP session | Ten requests in one session can share one service |
| `application` | One per web application `ServletContext` | Shared across the web application |
| `websocket` | One per WebSocket session | Shared within that session |

`page` is **not** a standard Spring bean scope (JSP page scope is a separate concept). Request/session-scoped beans injected into singleton controllers commonly use **scoped proxies**, which locate the correct target at call time.

**Remember:** No scope automatically makes mutable code thread-safe. Even a session can receive concurrent requests; request-scoped objects can be used across multiple threads in some execution models.

## 3. HTTP requests, threads, stack, and heap

- In traditional Spring MVC/Tomcat, requests are typically handled by **reused worker threads**. One HTTP request does **not** necessarily create one new thread.
- The same singleton service can be invoked concurrently by many threads.
- Each method invocation has its own **local variables** and logical stack frame.
- Objects created with `new` normally live on the **heap**; a local variable may hold a reference to one. Heap location alone does not mean every thread can access an object.
- JIT optimizations can sometimes eliminate allocations, but this does not change the Java programming model.

### Unsafe: shared instance field

```java
@Service
class PaymentServiceImpl {
    private Payment payment = new Payment();

    void processPayment(String id) {
        payment.setPaymentId(id); // two threads modify the SAME object
    }
}
```

Thread A can set `PAY-100` and Thread B can overwrite it with `PAY-200`. Spring does not automatically synchronize singleton methods.

### Safer: separate local object per invocation

```java
@Service
class PaymentServiceImpl {
    void processPayment(String id) {
        Payment payment = new Payment();
        payment.setPaymentId(id);
        // repository.save(payment);
    }
}
```

Each call creates its own `Payment` object and local reference. This avoids sharing *this payment object*, provided it is not passed to shared code that mutates it unsafely.

### Subtle unsafe example

```java
private Payment payment;
void processPayment(String id) {
    payment = new Payment(); // each thread creates an object
    payment.setPaymentId(id); // but the SHARED field may now point to another thread's object
}
```

**Two approaches (keep the wording consistent):**

1. **Don't share mutable state.** Keep request-specific changing values in local variables or separately owned objects.
2. **Share mutable state safely.** If sharing is necessary, use the appropriate concurrency mechanism and understand its guarantees.

## 4. `final`, `ArrayList`, and `AtomicInteger`

```java
private final Payment payment = new Payment();
```

`final` means **the reference cannot be reassigned** after initialization. It does **not** prevent `payment.setPaymentId(...)` from modifying the object's fields. It does not automatically provide thread safety.

```java
private final List<Payment> payments = new ArrayList<>();
```

The list reference is final, but the list is mutable. Concurrent `payments.add(...)` is not safe without coordination. `Collections.synchronizedList(...)` synchronizes individual operations; compound actions may need additional synchronization.

```java
private final AtomicInteger counter = new AtomicInteger();
```

- `counter.incrementAndGet()` is an **atomic increment**. If 100 successful calls each increment once, the result is 100.
- This is **not** equivalent:

```java
int value = counter.get();
counter.set(value + 1);
```

Two threads can both read zero and both set one. `get()` and `set()` are individually atomic, but the **combined sequence is not**.

## 5. JDK, JRE, JVM, and the Java 27 output

The Mac output showed Oracle Java **27.0.1.1**, **64-bit HotSpot Server VM**, `mixed mode`, `sharing`.

- **JDK:** Development tools (`javac`, `java`, `jar`, `javap`, `jcmd`) plus runtime.
- **Runtime:** Java platform modules/libraries and the JVM.
- **HotSpot JVM:** Class loading, execution, memory, garbage collection, JIT compilation.
- **Mixed mode:** Interpretation and JIT-compiled execution.
- **Sharing:** Class Data Sharing (CDS), not sharing Spring beans between processes.
- **Heap:** Java objects; **thread stack:** per-invocation execution state; **Metaspace:** class metadata; **code cache:** generated machine code.
- **G1 GC:** Garbage collector selected by `-XX:+UseG1GC` in the observed JVM invocation.
- **CompressedOops:** Compressed object references enabled in that invocation.
- **MaxHeapSize=17179869184:** 16 GiB maximum heap, **not** 16 GiB immediately used.

A JVM process also uses native memory outside the Java heap. Multiple OpenShift replicas have separate JVMs and separate Spring contexts.

## 6. Creating custom annotations and `@Retention`

An annotation **provides information**. By itself it does not execute logic.

```java
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface TrackExecutionTime { }
```

| Retention | In `.class` file? | Visible through ordinary runtime reflection? |
|---|---|---|
| `SOURCE` | No | No |
| `CLASS` (default if omitted) | Yes | No |
| `RUNTIME` | Yes | Yes |

- `@Target(METHOD)` restricts where the annotation may be applied.
- `@Retention(RUNTIME)` allows reflective lookup while the application runs.
- `javap -v PaymentServiceImpl` can show `RuntimeVisibleAnnotations` (runtime retention) or `RuntimeInvisibleAnnotations` (class retention).
- A compile-time annotation processor and runtime reflection are **different mechanisms**.

## 7. Java Reflection

Reflection lets running Java code inspect class information and dynamically create objects, access fields, invoke methods, or inspect annotations.

```java
Class<?> type = PaymentServiceImpl.class; // does NOT create a PaymentServiceImpl
Object service = type.getDeclaredConstructor().newInstance(); // DOES create one
Method method = type.getDeclaredMethod("processPayment", String.class);
method.invoke(service, "PAY-100");
```

Other ways to obtain class metadata: `object.getClass()` and `Class.forName("fully.qualified.Name")`.

```java
Method m = PaymentServiceImpl.class.getDeclaredMethod("processPayment", String.class);
boolean annotated = m.isAnnotationPresent(TrackExecutionTime.class);
```

Reflection access to private members can be restricted by Java module encapsulation. Spring also uses class-file metadata readers, proxies, and other mechanisms; **not everything Spring does is reflection**.

## 8. What happens when Spring Boot starts?

Your actual main class:

```java
package au.com.spring.example.spring7withspringboot4;

@SpringBootApplication
public class Spring7WithSpringBoot4Application {
    public static void main(String[] args) {
        SpringApplication.run(Spring7WithSpringBoot4Application.class, args);
    }
}
```

Simplified sequence:

1. JVM invokes `main()`.
2. `SpringApplication.run(...)` constructs/configures a `SpringApplication` object.
3. Spring Boot prepares environment and startup helpers.
4. It creates an appropriate `ApplicationContext`.
5. The context is prepared and **refreshed**; bean definitions are processed, dependencies resolved, and non-lazy singleton beans instantiated and initialized.
6. A web server starts if this is a web application; startup callbacks/runners execute; the app becomes ready.

**Distinguish the components:**

- `SpringApplication`: Coordinates startup, **not** the bean container itself.
- `ApplicationContext`: The Spring container interface/context managing beans.
- `BeanFactory`: Core bean creation and retrieval contract.
- `BeanDefinition`: Metadata describing how to create/configure a bean.

### Constructor you inspected

```java
public SpringApplication(@Nullable ResourceLoader resourceLoader, Class<?>... primarySources) {
    this.resourceLoader = resourceLoader;
    Assert.notNull(primarySources, "'primarySources' must not be null");
    this.primarySources = new LinkedHashSet<>(Arrays.asList(primarySources));
    this.properties.setWebApplicationType(WebApplicationType.deduce());
    this.bootstrapRegistryInitializers = new ArrayList<>(
        getSpringFactoriesInstances(BootstrapRegistryInitializer.class));
    setInitializers((Collection) getSpringFactoriesInstances(ApplicationContextInitializer.class));
    setListeners((Collection) getSpringFactoriesInstances(ApplicationListener.class));
    this.mainApplicationClass = deduceMainApplicationClass();
}
```

`getSpringFactoriesInstances(...)` discovers and instantiates registered **startup extension objects**. These are **not automatically Spring beans**. This factory-loading mechanism is distinct from component scanning and from `BeanFactory` creating managed beans.

- `BootstrapRegistryInitializer`: Early bootstrap setup.
- `ApplicationContextInitializer`: Customize context before refresh.
- `ApplicationListener`: Respond to application events.
- `WebApplicationType.deduce()`: Infer web/non-web application type from classpath.

## 9. Why your `main()` printed annotations twice

Your test:

```java
System.out.println("List of annotations Start");
for (Annotation annotation : Spring7WithSpringBoot4Application.class.getAnnotations()) {
    System.out.println(annotation.annotationType().getName());
}
System.out.println("List of annotations end");
SpringApplication.run(Spring7WithSpringBoot4Application.class, args);
```

Observed the annotation list **twice**, followed by a log with thread name **`restartedMain`**. Your classpath included **`spring-boot-devtools-4.2.1.jar`**.

**Explanation:** DevTools deliberately reinvokes the application `main()` under its **restart class loader** during initial startup. It is not evidence of a source-file change, nor does it require a second JVM. Code placed before `SpringApplication.run()` may execute twice in this development setup.

For a cleaner startup experiment, use an IntelliJ **VM option**:

```text
-Dspring.devtools.restart.enabled=false
```

Or temporarily remove DevTools from the development classpath. For a completely early disable, use the JVM system property rather than relying on an application property read later in startup.

Your project had `spring-boot-starter`, but no web starter in the shown classpath, so it was a **non-web application** and exited normally (`exit code 0`) after startup.

## 10. Other Spring Boot tools we distinguished

| Tool | Purpose | Needed for basic bean learning? |
|---|---|---|
| DevTools | Development-time restarts, LiveReload and defaults | Optional; disable restart while tracing startup |
| Configuration Processor | Generates `META-INF/spring-configuration-metadata.json` for IDE tooling | No; useful with `@ConfigurationProperties` |
| Docker Compose support | Starts/stops supported development containers and creates service connections | No; useful for PostgreSQL/Kafka exercises |
| Lombok | Generates boilerplate Java methods/constructors at compile time | No; write constructors manually first |
| Spring Modulith | Organizes and verifies business-oriented modules in one application | Later, after core Spring |
| Maven multi-module | Organizes several Maven builds with parent `<modules>` | Optional for learning repository organization |

**Maven multi-module ≠ Spring Modulith.** Maven modules are build units; Modulith modules are architectural boundaries inside an application.

## 11. Repository and version strategy

Use **one GitHub repository** with directories/modules for concepts, rather than a long-lived Git branch for each topic. Use temporary feature branches for changes and merge them back into `main`.

Your experimental environment: **JDK 27 + Spring Boot 4.2.1 + Spring Framework 7.1.1**. Your books cover Spring 6 and Boot 3, so verify APIs and startup behaviour in the newer source rather than assuming they are identical. Spring Boot manages compatible Spring Framework versions; generally avoid overriding those versions without a reason.

### Three books to read by topic, in parallel

1. *Spring in Action*, 6th ed.: practical introduction.
2. *Spring Boot 3 and Spring Framework 6* (Christian Ullenboom): API and configuration understanding.
3. *Pro Spring 6*: deeper design and internal mechanisms.

For each topic: **read → predict behaviour → experiment → debug source → record Spring 6 vs 7 differences**.

## 12. Useful experiments and commands

```bash
java -version
javac -version
java -XX:+PrintCommandLineFlags -version
java -XX:+PrintFlagsFinal -version
javap -v PaymentServiceImpl
mvn -version
```

For Spring startup logging in `application.properties`:

```properties
logging.level.org.springframework.beans.factory.support=DEBUG
logging.level.org.springframework.context=DEBUG
debug=true
```

Keep the output manageable; `logging.level.root=DEBUG` can be very noisy.

## 13. Tomorrow's starting point

**Do not add more example classes until the current startup path is clear.**

1. Disable DevTools restart using the JVM option above.
2. Put a breakpoint on `SpringApplication.run(...)` in the existing main class.
3. Step into `SpringApplication` and identify where the application context is created.
4. Find `refreshContext(context)` / the context's `refresh()` path.
5. Note when bean definitions are registered versus when singleton objects are actually constructed.
6. Compare the relevant code with the three books, noting any Spring 7 / Boot 4 differences.

### Three rules to keep visible

- **Bean scope controls sharing. Thread safety controls whether sharing is safe.**
- **`final` prevents reference reassignment, not mutation of the referenced object.**
- **Annotations describe; other code reads them and acts.**

---
*These notes consolidate our learning discussion and example observations. Code snippets are educational and may omit imports or surrounding classes for clarity.*
