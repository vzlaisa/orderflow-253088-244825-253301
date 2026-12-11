# OrderFlow — Student Starter

OrderFlow funciona localmente, pero deliberadamente NO contiene el delivery system del curso.

## ¿De qué trata el sistema?

OrderFlow simula el procesamiento de pedidos de una empresa. Su API permite registrar pedidos asociados con un cliente, consultar los pedidos existentes y verificar el estado de salud del servicio. También incluye un componente de notificaciones que, más adelante, se preparará para ejecutarse como una función AWS Lambda.

La funcionalidad de negocio inicial es deliberadamente pequeña porque el propósito del proyecto no es construir una tienda completa. Durante el semestre, el equipo transformará la manera en que OrderFlow se integra, prueba, empaqueta, entrega, despliega, aprovisiona y observa mediante prácticas DevOps reproducibles.

## Arquitectura
 
El proyecto cuenta con dos módulos independientes:
 
| Módulo | Tecnología | Responsabilidad |
|---|---|---|
| `orders-api` | Spring Boot 3 (Java 21) | API REST para crear y consultar pedidos, con almacenamiento en memoria y health endpoint vía Actuator |
| `notifications-lambda` | Java plano (sin framework) | Genera mensajes de confirmación de pedido y se despliega como función AWS Lambda mediante `Handler` |

## Requisitos

- Java 21
- Maven 3.9+
- Git
- Terraform 1.11 o superior (para validar la infraestructura en local)
- Docker (para construir la imagen de `orders-api`)
- AWS CLI (para invocar la Lambda una vez desplegada)

Para Kubernetes: Minikube, kubectl y Kompose (ver [Despliegue de orders-api en Kubernetes](#despliegue-de-orders-api-en-kubernetes-minikube)).

## Bootstrap del repositorio del equipo

Cada equipo crea en la Sesión 1 su propio repositorio GitHub, por ejemplo `orderflow-equipo-03`. Ese repositorio será la **source of truth** durante todo el semestre.

Importen el starter y creen el baseline:

```bash
git init
git add .
git commit -m "chore: import OrderFlow baseline"
git branch -M main
git remote add origin <URL>
git push -u origin main
```

Otro integrante verifica la reproducibilidad desde un fresh clone:

```bash
git clone <URL>
cd <repo>
git log --oneline -1
mvn clean test
mvn package
```

Branching formal inicia en Semana 2. Pull Requests, Code Review y quality gates inician en Semana 3.

## Baseline

```bash
mvn clean test
mvn package
mvn -pl orders-api spring-boot:run
```

Prueba:

```bash
curl http://localhost:8080/actuator/health
Invoke-RestMethod -Uri "http://localhost:8080/api/orders" -Method Post -ContentType "application/json" -Body '{"customerId":"team-demo","total":150.00}'
curl http://localhost:8080/api/orders
```

## API de `orders-api`
 
Base path: `/api/orders`
 
| Método | Ruta | Descripción | Body |
|---|---|---|---|
| `POST` | `/api/orders` | Crea un pedido | `{"customerId": string, "total": number}` |
| `GET` | `/api/orders` | Lista todos los pedidos | — |
| `GET` | `/api/orders/{id}` | Consulta un pedido por id (404 si no existe) | — |
| `GET` | `/actuator/health` | Estado de salud del servicio | — |
 
Reglas de validación al crear un pedido:
- `customerId` es requerido (no nulo ni vacío).
- `total` debe ser un número positivo.
Cada pedido creado recibe un `id` autoincremental (inicia en 1001) y un estado inicial `CREATED`. Los estados posibles son `CREATED`, `CONFIRMED` y `CANCELLED`. El almacenamiento es en memoria, por lo que los datos se pierden al reiniciar el servicio.
 
## Módulo `notifications-lambda`

Contiene la lógica de generación de mensajes de confirmación (`NotificationService`). `NotificationMessage` es el registro con `orderId`, `customerId` y el texto del mensaje.

`Handler` es el punto de entrada de AWS Lambda: recibe el evento, llama a `NotificationService` y devuelve la confirmación como JSON. El evento puede llegar de forma directa (botón *Test* o `aws lambda invoke`) o dentro de `queryStringParameters` (Function URL).

| Campo del evento | Obligatorio | Descripción |
|---|---|---|
| `orderId` | Sí | Identificador del pedido. Si falta o está en blanco, la invocación termina en error (`orderId required`) |
| `customerId` | No | Identificador del cliente |

Ejemplo de respuesta para `{"orderId":"1001","customerId":"c-1"}`:

```json
{"orderId":"1001","customerId":"c-1","message":"Order 1001 confirmed","version":"manual"}
```

El handler que se configura en Lambda es `mx.edu.orderflow.notifications.Handler::handleRequest`.

## Pruebas
 
Cada módulo cuenta con pruebas unitarias con JUnit 5:
 
```bash
mvn clean test
```
 
- `OrderServiceTest`: valida la creación correcta de pedidos y el rechazo de totales negativos.
- `NotificationServiceTest`: valida la generación del mensaje de confirmación.
- `HandlerTest`: valida la respuesta del handler con un evento directo y con `queryStringParameters`, y que falle cuando falta el `orderId` o está en blanco.

## Infraestructura como código (Terraform)

La carpeta `infra/` crea la función `notifications-lambda` en AWS con Terraform (versión 1.11 o superior).

| Archivo | Contenido |
|---|---|
| `main.tf` | Backend S3, proveedor de AWS, rol de ejecución de la Lambda, política de logs y la función (con rastreo X-Ray activo) |
| `variables.tf` | Variables `prefijo`, `jar`, `memoria` y `timeout` |
| `outputs.tf` | Salidas `function_name`, `function_arn` y `cuenta` |
| `observability.tf` | Variable `alert_email`, tema SNS, suscripción por correo, alarma de errores y permiso de X-Ray |

**Estado remoto.** El estado de Terraform se guarda en el bucket `orderflow-terraform-state-zubia-2026` en `us-east-2`, con bloqueo nativo (`use_lockfile`), de modo que el equipo y el pipeline trabajan sobre el mismo estado. El bucket se creó a mano y no lo administra Terraform. El estado nunca se sube a Git. Si el nombre o región reales del bucket difieren, actualiza el bloque `backend "s3"` en `infra/main.tf` antes de abrir el PR.

**Variables.**

| Variable | Valor por defecto | Descripción |
|---|---|---|
| `prefijo` | `notifications` | Inicio del nombre de los recursos (la función queda como `notifications-lambda`) |
| `jar` | `../notifications-lambda/target/notifications-lambda-0.1.0-SNAPSHOT.jar` | Ruta del `.jar` que genera `mvn package` |
| `memoria` | `512` | Memoria de la función en MB (entre 128 y 1024) |
| `timeout` | `10` | Segundos máximos por invocación |
| `alert_email` | *(sin valor)* | Correo que recibe los avisos de la alarma. Está en `observability.tf` y el pipeline la toma de la variable `ALERT_EMAIL` del repositorio |

### Validar en local (sin credenciales de AWS)

Desde la raíz del repositorio:

```bash
mvn -B package -pl notifications-lambda -am
cd infra
terraform fmt -check
terraform init -backend=false
terraform validate
```

No se ejecuta `terraform plan` ni `terraform apply` desde una laptop, de eso se encarga el pipeline.

### Invocar la Lambda

Después del despliegue:

```bash
aws lambda invoke --function-name notifications-lambda \
  --cli-binary-format raw-in-base64-out \
  --payload '{"orderId":"1001","customerId":"c-1"}' salida.json
```

Un evento sin `orderId` termina en error de la función, y es el caso que detecta la alarma (ver [Observabilidad](#observabilidad-alarma-logs-insights-y-x-ray)).

## Pipeline de infraestructura

El workflow `.github/workflows/infra.yml` aplica el flujo **Pull Request → plan → revisión → merge → apply**:

| Evento | Qué ocurre |
|---|---|
| Pull Request a `main` | Compila el `.jar` con pruebas, ejecuta `terraform fmt -check`, `init`, `validate` y `plan`. **No cambia nada en AWS** |
| Push (merge) a `main` | Repite el flujo y ejecuta `terraform apply` con el plan revisado |

Reglas del flujo:

- Todo cambio de infraestructura entra por Pull Request aprobado por otro integrante. No hay push directo a `main` ni `apply` desde una laptop.
- Solo corre si se cambia `infra/`, `notifications-lambda/`, el `pom.xml` o el propio workflow.
- La autenticación con AWS usa **OIDC**, no hay claves de acceso guardadas en el repositorio.
- Nunca corren dos ejecuciones de Terraform a la vez (`concurrency`).

### Configuración requerida en GitHub

En **Settings → Secrets and variables → Actions → Variables** (son datos de configuración, no secretos):

| Variable | Para qué se usa |
|---|---|
| `AWS_TERRAFORM_ROLE_ARN` | ARN del rol de IAM `orderflow-terraform` que asume el pipeline por OIDC |
| `AWS_REGION` | Región de AWS donde está el bucket del estado y se crea la función (`us-east-2`) |
| `ALERT_EMAIL` | Correo que se suscribe al tema SNS de la alarma. Se pasa a Terraform como `TF_VAR_alert_email`. Sin ella el `plan` falla |

El rol de IAM debe tener una *trust policy* para el proveedor OIDC `token.actions.githubusercontent.com`, con audiencia `sts.amazonaws.com`. Este repositorio usa el formato inmutable de GitHub para `sub`, que incorpora los IDs del owner y del repositorio. Los sujetos de este repositorio son:

```text
repo:vzlaisa@147114185/orderflow-253088-244825-253301@1345523407:pull_request
repo:vzlaisa@147114185/orderflow-253088-244825-253301@1345523407:ref:refs/heads/main
```

El rol necesita permisos para leer/escribir el objeto de estado y su archivo de bloqueo en el bucket, y para administrar los recursos declarados en `infra/`: rol de ejecución y adjuntos de política IAM (incluido `AWSXRayDaemonWriteAccess`), función Lambda, tema y suscripción de SNS y alarmas de CloudWatch.

### Verificación de AWS por Integrante A

Antes de ejecutar el workflow, confirma en la consola de AWS:

1. En **S3 → Buckets**, existe `orderflow-terraform-state-zubia-2026` y su región es `US East (Ohio) us-east-2`.
2. En **IAM → Identity providers**, existe `token.actions.githubusercontent.com`; su audiencia incluye `sts.amazonaws.com`.
3. En **IAM → Roles → orderflow-terraform → Trust relationships**, la política incluye los dos `sub` inmutables anteriores y el `aud` `sts.amazonaws.com`.
4. En **IAM → Roles → orderflow-terraform → Permissions**, están los permisos de backend S3 y de los recursos declarados por Terraform. Evita adjuntar permisos administrativos amplios si pueden limitarse a los recursos del proyecto.
5. En GitHub → **Settings → Secrets and variables → Actions → Variables**, `AWS_TERRAFORM_ROLE_ARN` contiene el ARN de `orderflow-terraform` y `AWS_REGION` vale `us-east-2`.
6. Abre un PR a `main`: el job debe autenticarse por OIDC y llegar a `Plan`. Tras revisar y fusionar el PR, el job de `main` debe terminar `Apply`; entonces confirma en **Lambda → Functions** que aparece `notifications-lambda` en `us-east-2`.

## Observabilidad (alarma, Logs Insights y X-Ray)

La observabilidad de `notifications-lambda` también es código: se crea con el mismo pipeline que la función.

| Recurso | Qué hace |
|---|---|
| Tema SNS `orderflow-alertas` | Canal por el que salen los avisos |
| Suscripción por correo | Envía los avisos al correo de `ALERT_EMAIL` |
| Alarma `notifications-lambda-errores` | Vigila la métrica `Errors` de la Lambda (suma cada 60 s, umbral mayor a 0). Avisa al pasar a `ALARM` y al volver a `OK` |
| Rastreo activo (X-Ray) | `tracing_config` en modo `Active` en la función y permiso `AWSXRayDaemonWriteAccess` en su rol |

### Confirmar la suscripción

Tras el primer `apply`, SNS envía un correo de confirmación. Hay que abrirlo y hacer clic en *Confirm subscription*. Hasta entonces la suscripción queda pendiente y no llegan los avisos de la alarma. En SNS → Subscriptions debe aparecer como `Confirmed`.

### Provocar el error y ver la alarma

Con la función ya desplegada, invoca la Lambda con un evento sin `orderId`:

```bash
aws lambda invoke --region us-east-2 --function-name notifications-lambda \
  --cli-binary-format raw-in-base64-out \
  --payload '{"customerId":"c-1"}' salida.json
```

La respuesta trae `"FunctionError": "Unhandled"`. En CloudWatch → Alarmas, `notifications-lambda-errores` pasa a `ALARM` en uno a tres minutos y llega un correo. Para volver a `OK`, invoca la función con un `orderId` válido y espera unos minutos sin errores. Las transiciones se ven en la pestaña *Historial* de la alarma, en UTC.

No se cambia la alarma ni ningún recurso desde la consola ni desde CloudShell. Cualquier ajuste entra por PR.

### Consultas de Logs Insights

Están en `observability/queries/` y se ejecutan sobre el grupo `/aws/lambda/notifications-lambda`:

| Archivo | Qué responde |
|---|---|
| `01-errores.txt` | Qué errores hubo y cuándo |
| `02-duracion.txt` | Invocaciones y duración (promedio, p95 y máximo) cada 5 minutos |
| `03-cold-starts.txt` | Cuántos arranques en frío hubo y cuánto tardaron |

Copia el contenido del archivo en CloudWatch → Logs Insights y ejecútalo. Si añades `sort` o `limit` después de un `stats`, no hace falta: la consola los agrega por defecto, pero el archivo del repositorio es la versión de referencia.

### Rastreo con X-Ray

Con el rastreo activo, cada invocación genera una traza. Se ve en CloudWatch → X-Ray traces, y la función muestra *Active tracing: Enabled* en Configuration → Monitoring and operations tools.

### Métricas DORA

El cálculo de las cinco métricas con los runs de `infra.yml`, la fuente de cada número y la mejora propuesta están en [`observability/dora.md`](observability/dora.md).

## Despliegue de orders-api en Kubernetes (Minikube)

`orders-api` corre en Minikube con dos réplicas. El `docker-compose.yml` describe el servicio, Kompose genera los manifiestos y luego se corrigen a mano.

| Archivo | Contenido |
|---|---|
| `docker-compose.yml` | Servicio `orders-api`: build desde la raíz con el `Dockerfile`, imagen `orders-api:1.0.0`, puerto 8080 y Service tipo `nodeport` |
| `.dockerignore` | Excluye `.git`, `.idea`, `target`, `k8s`, `docs` e `infra` del contexto de build |
| `k8s/orders-api-deployment.yaml` | Deployment con 2 réplicas, `readinessProbe` en `/actuator/health`, `imagePullPolicy: IfNotPresent` y `resources` |
| `k8s/orders-api-service.yaml` | Service `NodePort` en el puerto 8080 |
| `k8s/correcciones.md` | Lo que generó Kompose, el problema y la corrección |

### Qué se corrigió de lo que generó Kompose

| Qué generó Kompose | Corrección |
|---|---|
| `replicas: 1` | `replicas: 2` |
| Sin `readinessProbe` | `httpGet` a `/actuator/health`, puerto 8080 |
| Sin `imagePullPolicy` | `IfNotPresent`, porque la imagen solo existe local en Minikube |
| Sin `resources` | `requests` y `limits` de CPU y memoria |
| Anotaciones con rutas locales (`C:\Users\...`) | Se eliminaron |
| Puerto con `name: "8080"` | `name: http` |

El detalle está en [`k8s/correcciones.md`](k8s/correcciones.md). La salida original de Kompose y las correcciones están en commits separados (`10b8ec0` y `c86a20d`), para ver el diff:

```bash
git diff 10b8ec0 c86a20d -- k8s/
```

### Desplegar en Minikube

Con Docker Desktop abierto, desde la raíz del repositorio:

```bash
docker compose build
minikube start --driver=docker
minikube image load orders-api:1.0.0
kubectl apply -f k8s/
kubectl get pods
```

Deben aparecer dos pods `orders-api-*` en `1/1 Running`. Mientras la aplicación arranca se ven en `0/1`, porque Kubernetes espera a que `/actuator/health` responda antes de enviarles tráfico.

### Probar la API

En una segunda terminal, déjala abierta (con el driver de Docker el túnel termina si se cierra):

```bash
minikube service orders-api --url
```

Con la URL que muestre:

```bash
curl http://127.0.0.1:<puerto>/actuator/health
curl http://127.0.0.1:<puerto>/api/orders
```

`/actuator/health` debe responder `UP` y `/api/orders` una lista vacía. En PowerShell usa `curl.exe` o `Invoke-RestMethod`, porque `curl` es un alias de `Invoke-WebRequest`.

Para comprobar réplicas y readiness:

```bash
kubectl describe deploy orders-api | grep -E "Replicas|Readiness|Image"
```

En PowerShell: `kubectl describe deploy orders-api | Select-String "Replicas|Readiness|Image"`.

### Advertencias

* **No vuelvas a ejecutar `kompose convert -o k8s/`**: sobrescribe las correcciones. Si hay que cambiar algo, edita los YAML directamente.
* `OrderService` guarda los pedidos en memoria, así que con 2 réplicas cada pod tiene su propio estado: un `POST` y el `GET` siguiente pueden caer en pods distintos. Resolverlo requiere una base de datos compartida.
* La imagen se carga con `minikube image load` y no desde un registro. Si reconstruyes la imagen, cárgala de nuevo y reinicia con `kubectl rollout restart deploy orders-api`.

## Análisis de calidad (SonarCloud)
 
El workflow `.github/workflows/calidad.yml` corre en cada push y pull request contra `main`:
 
1. Checkout del repositorio.
2. Configuración de Java.
3. `mvn verify` (build y pruebas) seguido del plugin de Sonar para Maven, que envía el análisis a **SonarCloud**.

### Requisitos para que el análisis corra
 
- Una organización creada en [SonarCloud](https://sonarcloud.io).
- Un proyecto en esa organización vinculado a este repositorio.
- Los secrets configurados en **Settings → Secrets and variables → Actions** del repositorio de GitHub (no se exponen credenciales):
  
| Secret | Para qué se usa |
|---|---|
| `SONAR_TOKEN` | Token de autenticación contra SonarCloud (permiso de análisis sobre el proyecto) |
| `SONAR_PROJECT_KEY` | Identifica el proyecto dentro de SonarCloud |
| `SONAR_ORGANIZATION` | Organization key de SonarCloud (obligatoria en SonarCloud, a diferencia de una instancia self-hosted) |
| `SONAR_HOST_URL` | URL del servidor Sonar (`https://sonarcloud.io` para SonarCloud) |
| `GITHUB_TOKEN` | Provisto automáticamente por GitHub Actions, no se configura manualmente |

### Ejecutar el análisis en local
 
Requiere tener `SONAR_TOKEN`, `SONAR_PROJECT_KEY`, `SONAR_ORGANIZATION` y `SONAR_HOST_URL` como variables de entorno o pasarlos como propiedades `-D`:
 
```bash
mvn verify org.sonarsource.scanner.maven:sonar-maven-plugin:sonar \
  -Dsonar.projectKey=$SONAR_PROJECT_KEY \
  -Dsonar.organization=$SONAR_ORGANIZATION \
  -Dsonar.host.url=$SONAR_HOST_URL \
  -Dsonar.token=$SONAR_TOKEN
```
 
El resultado queda visible en el dashboard del proyecto en SonarCloud.

## Evidencia acumulativa

No sobrescriban evidencias anteriores. Cada Sprint conserva su propio archivo:

```text
docs/evidence/
├── sprint-00.md
├── sprint-01.md
├── sprint-02.md
├── sprint-03.md
├── sprint-04.md
├── sprint-05.md
├── sprint-06.md
└── sprint-07.md
```

Usen PR, pipeline, deployment o infraestructura sólo cuando ya correspondan al Sprint. Antes de eso registren: `N/A — todavía no corresponde a este Sprint.`

## Regla del semestre

No implementen por adelantado `.github/workflows`, `delivery`, `infra`, `k8s` u `observability`. Esas carpetas se desarrollan progresivamente como evidencia de aprendizaje.
