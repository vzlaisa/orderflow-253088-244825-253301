# Avance final: OrderFlow

Repositorio: `vzlaisa/orderflow-253088-244825-253301`

## Quién hizo qué

| Integrante | GitHub | Entregables | Trabajo realizado |
|---|---|---|---|
| A | `Camila-Zubia` | 1, 2 y 4 (AWS) | Bucket S3 del estado de Terraform, rol `orderflow-terraform` con confianza OIDC con GitHub, suscripción de SNS, prueba del error de la Lambda, consultas de Logs Insights, revisión de X-Ray y capturas de la consola de AWS |
| B | `vzlaisa` | 1 y 2 | Código de `infra/` (variables, outputs, backend en S3), `Handler` y pruebas de `notifications-lambda`, workflow `.github/workflows/infra.yml` con OIDC y PR de prueba con plan y apply |
| C | `xime-gif` | 3, 4 (código) y 5 | `docker-compose.yml`, manifiestos de Kompose corregidos, alarma, tema SNS y X-Ray en Terraform, consultas de Logs Insights, métricas DORA y este documento |

---

## 1. Infraestructura como código (`notifications-lambda` + Terraform + S3)

La función Lambda `notifications-lambda` (Java 21) se crea con Terraform desde `infra/`: variables (`variables.tf`), salidas (`outputs.tf`) y el resto de recursos (`main.tf`): rol de ejecución, adjunto de la política de logs y la función. El estado (`terraform.tfstate`) se guarda en el bucket S3 `orderflow-terraform-state-zubia-2026` (`us-east-2`) con bloqueo nativo (`use_lockfile`), de modo que el equipo y el pipeline trabajan sobre el mismo estado.

Se integró con el PR #7.

---

## 2. Pipeline CI/CD con GitHub Actions y OIDC

El workflow `.github/workflows/infra.yml` ejecuta `terraform fmt -check`, `init`, `validate` y `plan` en cada Pull Request hacia `main`, y `terraform apply` al hacer merge a `main`. Se autentica contra AWS por **OIDC** con el rol `orderflow-terraform`, sin llaves de acceso guardadas. Las acciones de terceros están fijadas a un commit completo y `concurrency` evita dos ejecuciones simultáneas sobre el mismo estado.

En el PR #7 el plan falló tres veces (runs #1 a #3) por errores de configuración y pasó en la cuarta (run #4). Tras el merge, el run #5 hizo el `apply` en `main` el 8 de diciembre a las 14:07 (GMT-7).

---

## 3. Orquestación en Kubernetes (Minikube + Kompose)

`orders-api` se describe en `docker-compose.yml`, se construye desde la raíz del repositorio (el `Dockerfile` compila con `mvn -pl orders-api -am` y necesita el `pom.xml` padre) y Kompose genera los manifiestos en `k8s/`. La salida original está en el commit `10b8ec0` y las correcciones en `c86a20d`:

```
git diff 10b8ec0 c86a20d -- k8s/
```

| Qué generó Kompose | Corrección |
|---|---|
| `replicas: 1` | `replicas: 2` |
| Sin `readinessProbe` | `httpGet` a `/actuator/health`, puerto 8080, retraso inicial de 20 s |
| Sin `imagePullPolicy` | `IfNotPresent`, porque la imagen se carga localmente con `minikube image load` |
| Sin `resources` | `requests` y `limits` de CPU y memoria |
| Anotaciones con rutas locales (`C:\Users\...`) | Se eliminaron |
| Puerto con `name: "8080"` | `name: http` |

El Service es `NodePort` para poder abrirlo con `minikube service`. El detalle y las limitaciones (los pedidos viven en la memoria de cada pod) están en [`k8s/correcciones.md`](../k8s/correcciones.md). Se integró con el PR #9.

Al aplicar los manifiestos, los pods pasaron de `0/1` (26 s) a `1/1 Running` (68 s): Kubernetes esperó a que `/actuator/health` respondiera antes de enviarles tráfico.

---

## 4. Observabilidad: SNS, alarma, Logs Insights y X-Ray

El código está en `infra/observability.tf` y se integró con el PR #10: tema SNS `orderflow-alertas`, suscripción por correo, alarma `notifications-lambda-errores` sobre la métrica `Errors` (periodo de 60 s, umbral mayor a 0, avisa al pasar a ALARM y al volver a OK) y adjunto de `AWSXRayDaemonWriteAccess` al rol de la función. En `main.tf` se activó `tracing_config` en modo `Active`. El `plan` del PR mostró `4 to add, 1 to change, 0 to destroy`.

### 4.1 Suscripción de SNS

La suscripción por correo quedó en estado `Confirmed`.

### 4.2 Prueba del error y ciclo de la alarma (OK → ALARM → OK)

Se invocó la Lambda con un evento sin `orderId`, caso en que la función termina en error (`orderId required`). [Indicar exactamente cómo se provocó, según A.] Historial de la alarma (GMT-7; CloudWatch muestra UTC):

| Hora | Cambio |
|---|---|
| 9 dic 17:45 | Alarma creada con el `apply` del PR #10 |
| 10 dic 13:04:25 | OK → ALARM |
| 10 dic 13:17:25 | ALARM → OK |

En cada cambio de estado se ejecutó la acción de SNS y llegó el correo.

### 4.3 Consultas de Logs Insights

Las consultas están en `observability/queries/`. Se ejecutaron en el grupo `/aws/lambda/notifications-lambda`.

| Archivo | Qué responde | Resultado |
|---|---|---|
| `01-errores.txt` | Qué errores hubo y cuándo | 3 coincidencias tras provocar el error |
| `02-duracion.txt` | Invocaciones y duración (promedio, p95, máximo) cada 5 min | [completar con los números] |
| `03-cold-starts.txt` | Cuántos arranques en frío y cuánto tardaron | [completar con los números] |

### 4.4 Rastreo con AWS X-Ray

Se habilitó el rastreo activo (*Active Tracing*) en `notifications-lambda`, confirmando el mapa de servicios y los segmentos de ejecución (incluyendo invocaciones exitosas y con excepción).

---

## 5. Métricas DORA y propuesta de mejora

Detalle completo, fuentes y cálculos en [`observability/dora.md`](../observability/dora.md). Resumen (modelo DORA 2024, 6 al 10 de diciembre):

| Métrica | Valor |
|---|---|
| Frecuencia de despliegue | 2 en 3 días (0.67 por día) |
| Lead time de un cambio | 39 h 39 min (PR #7) y 3 h 44 min (PR #10) |
| Tasa de fallos de cambios | 0 % (0 de 2) |
| Tiempo de recuperación tras un despliegue fallido | No aplica, ningún `apply` falló |
| Tasa de retrabajo de despliegues | 0 % (0 de 2) |

**Mejora propuesta:** validar en local (`terraform fmt -check`, `init -backend=false`, `validate`) antes de abrir el PR, agregar a la plantilla del PR los requisitos de AWS que confirma quien tiene la cuenta y activar la protección de la rama `main`. Se justifica porque 3 de los 5 runs de PR fallaron y el primer cambio tardó 39 h en llegar a `main`.

---

## 6. Control de versiones y entrega

Todo el código llegó a `main` por Pull Request, sin push directo ni `apply` desde una laptop o CloudShell.

| PR | Contenido | Autor | Aprobó | Merge |
|---|---|---|---|---|
| #7 | Lambda con Terraform y pipeline OIDC | `vzlaisa` | `Camila-Zubia` | 8 dic 14:07 |
| #9 | `orders-api` en Minikube con Kompose | `xime-gif` | `vzlaisa` | 9 dic 12:39 |
| #10 | Alarma, SNS y X-Ray | `xime-gif` | `Camila-Zubia` | 9 dic 17:44 |
