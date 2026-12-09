# Correcciones a los manifiestos generados por Kompose

Los manifiestos se generaron con `kompose convert -f docker-compose.yml -o k8s/` (commit `10b8ec0`) y se corrigieron a mano en el commit `c86a20d`.

Para ver el diff completo:

```
git diff 10b8ec0 c86a20d -- k8s/
```


## Correcciones aplicadas
1. Archivo: `deployment`
    - Qué generó Kompose: `réplicas: 1`
    - Problema: Una sola réplica; si el pod falla, el servidor se cae. La rúbrica pide 2.
    - Corrección: `réplicas: 2`

2. Archivo: `deployment`
    - Qué generó Kompose: Sin `readinessProbe`
    - Problema: Kubernetes enviaría tráfico a un pod cuya app (SpringBoot) aún está arrancando.
    - Corrección: `readinessProbe`con `httpGet` a `/actuator/health`, puerto 8080, `initialDelaySeconds: 20`, `periodSeconds: 5`, `failureThreshold: 6`

3. Archivo: `deployment`
    - Qué generó Kompose: Sin `imagePullPolicy`
    - Problema: La imagen solo existe en Minikube (cargada con `minikube image load`); si se usara `Always`, intentaría descargarla y fallaría.
    - Corrección: `imagePullPolicy: IfNotPresent` explícito

4. Archivo: `deployment`
    - Qué generó Kompose: Sin `resources`
    - Problema: Los pods no declaran CPU ni memoria, y el scheduler no puede planificar bien.
    - Corrección: `requests` (cpu 200m, memoria 256Mi) y `limits` (memoria 512Mi)

5. Archivo: `deployment` y `service`
    - Qué generó Kompose: Anotaciones `kompose.cmd`, `kompose.version` y `kompose.service.type`
    - Problema: `kompose.cmd` incluye una ruta local del equipo que no debe quedar en el repo.
    - Corrección: Se eliminaron las anotaciones.

6. Archivo: `service`
    - Qué generó Kompose: Puerto con `name: "8080"`
    - Problema: El nombre del puerto debe describir el protocolo, no repetir el número.
    - Corrección: `name: http`


## Revisado y sin cambios

- El `selector` del Service coincide con las etiquetas del Deployment (`io.kompose.service: orders-api`).
- El Service es `NodePort`, necesario para acceder desde Minikube con `minikube service`.
- `containerPort` y `targetPort` coinciden con el puerto real de la app (8080, confirmado en los logs de Tomcat).
- La imagen usa una etiqueta fija (`orders-api:1.0.0`), no `latest`.


## Evidencia de la readiness

Tras `kubectl apply`, los pods pasaron de `0/1 Running` (26 s) a `1/1 Running` (68 s). Kubernetes esperó a que `/actuator/health` respondiera antes de marcarlos como listos.


## Limitaciones conocidas

- `OrderService` guarda los pedidos en memoria. Con 2 réplicas cada pod tiene su propio estado, así que un `POST` en un pod no se ve en un `GET` que atienda el otro. Resolverlo requiere una base de datos compartida.
- La imagen se carga con `minikube image load` y no desde un registro.
- No se definió `livenessProbe`.