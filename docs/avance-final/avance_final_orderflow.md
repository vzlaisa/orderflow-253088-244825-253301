
## 1. Infraestructura como Código (`notifications-lambda` + Terraform + S3)

La función Lambda `notifications-lambda` fue aprovisionada mediante Terraform utilizando variables, outputs y almacenamiento remoto del estado (`terraform.tfstate`) en un bucket de Amazon S3.

---

## 2. Pipeline CI/CD con GitHub Actions y OIDC

El flujo de trabajo en `.github/workflows/infra.yml` ejecuta `terraform plan` automáticamente en cada Pull Request hacia `main` y `terraform apply` al aprobar y fusionar el PR, autenticándose contra AWS mediante **OIDC** (sin llaves estáticas).

---

## 3. Orquestación en Kubernetes (Minikube + Kompose)

El servicio `orders-api` se configuró en `docker-compose.yml` y se tradujo a manifiestos de Kubernetes en `k8s/` mediante **Kompose**, aplicando las siguientes correcciones manuales:
1. **Escalabilidad:** Se incrementó `replicas: 2` en el `Deployment` de `orders-api`.
2. **Disponibilidad (`readinessProbe`):** Se añadió sonda HTTP GET en `/health` (o endpoint de salud correspondiente) para garantizar que el tráfico solo llegue a pods listos.
3. **Exposición de servicio:** Ajuste de puertos y tipo de servicio (`NodePort` / `ClusterIP`) para pruebas locales en Minikube.

---

## 4. Observabilidad: SNS, Alarma, CloudWatch Logs Insights y X-Ray

### 4.1 Confirmación de Suscripción a Amazon SNS
Se verificó que el tópico SNS asociado a la alarma de errores tuviera la suscripción de correo electrónico en estado **`Confirmed`**.

### 4.2 Prueba de Fallo Controlado y Ciclo de Alarma (`OK` → `ALARM` → `OK`)
Se provocó el error esperado en `NotificationService.confirmation()` invocando la Lambda con un `orderId` vacío (`IllegalArgumentException: orderId required`)
---

### 4.3 Consultas en CloudWatch Logs Insights
Las definiciones de estas consultas se encuentran respaldadas en `observability/`.

---

### 4.4 Trazabilidad Distribuida con AWS X-Ray
Se habilitó el rastreo activo (*Active Tracing*) en `notifications-lambda`, confirmando el mapa de servicios y los segmentos de ejecución (incluyendo invocaciones exitosas y con excepción).

---

## 5. Métricas DORA y Propuesta de Mejora

El análisis detallado se encuentra en [`observability/dora.md`](../observability/dora.md).

---

## 6. Control de Versiones y Entrega

Todo el código fue integrado a `main` mediante Pull Requests revisados y aprobados entre integrantes del equipo.