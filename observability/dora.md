# Métricas DORA de orderflow

Periodo: 6 al 10 de diciembre de 2026 (corte provisional del 10 de diciembre).
Modelo: las cinco métricas de DORA 2024.
Alcance: los despliegues de infraestructura que ejecuta `.github/workflows/infra.yml`.
Un **despliegue** es un run del evento `push` a `main`, donde el job hace `apply`.
`orders-api` en Minikube se levanta a mano y queda fuera: no pasa por el pipeline.
Horas en GMT-7. CloudWatch muestra UTC (GMT-7 = UTC menos 7 horas).

## Datos base (Actions → Infraestructura (Terraform))

| Run | Evento | Rama / commit | Fecha | Resultado | Duración |
|---|---|---|---|---|---|
| #1 | PR #7 abierto | avance-4-infra-lambda | 7 dic 16:58 | Fallo | 1m 24s |
| #2 | PR #7 synchronize | avance-4-infra-lambda | 7 dic 17:06 | Fallo | 1m 41s |
| #3 | PR #7 synchronize | avance-4-infra-lambda | 8 dic 13:21 | Fallo | 1m 8s |
| #4 | PR #7 synchronize | avance-4-infra-lambda | 8 dic 13:55 | Éxito | 32s |
| #5 | push a main | ad3df21 (merge PR #7) | 8 dic 14:07 | Éxito (apply) | 48s |
| #6 | PR #10 abierto | observabilidad-lambda | 9 dic 15:53 | Éxito | 54s |
| #7 | push a main | 9568f56 (merge PR #10) | 9 dic 17:44 | Éxito (apply) | 58s |

## Las cinco métricas

| Métrica | Valor | Cómo se calculó | Fuente |
|---|---|---|---|
| Frecuencia de despliegue | 2 despliegues en 3 días (8 al 10 dic), 0.67 por día | Runs por `push` a `main` con `apply` exitoso ÷ días del periodo | Runs #5 y #7 |
| Lead time de un cambio | PR #7: 39 h 39 min. PR #10: 3 h 44 min. Promedio: 21 h 42 min | Del primer commit del PR (`git log`) al fin del `apply`. PR #7: 6 dic 22:28 (`4dc4ac7`) a 8 dic 14:07 + 48 s. PR #10: 9 dic 14:01 (`75fd2a6`) a 17:44 + 58 s | `git log`, runs #5 y #7 |
| Tasa de fallos de cambios | 0 % (0 de 2) | Despliegues a `main` que fallaron o requirieron hotfix o rollback ÷ total | Runs #5 y #7, ambos verdes |
| Tiempo de recuperación tras un despliegue fallido | No aplica: ningún `apply` falló | Tiempo entre un `apply` fallido y el siguiente exitoso | Runs #5 y #7 |
| Tasa de retrabajo de despliegues | 0 % (0 de 2), provisional | Despliegues no planeados, hechos para corregir un fallo anterior ÷ total. Los dos fueron cambios planeados | Runs #5 y #7; PR #8 por aclarar |

## Datos complementarios

- **Fallos antes del merge.** 3 de los 5 runs de PR fallaron (60 %), todos en el PR #7. El `plan` los detuvo antes de modificar AWS. El pipeline volvió a verde 20 h 57 min después del primer run rojo (run #1, 7 dic 16:58, al run #4, 8 dic 13:55).
- **Desglose del lead time del PR #7:** 18 h 30 min entre el primer commit y la apertura del PR, y 21 h 9 min entre la apertura y el merge.
- **Desglose del lead time del PR #10:** 1 h 52 min entre el primer commit y la apertura del PR, y 1 h 51 min entre la apertura y el merge.
- **Prueba de la alarma de la Lambda (provocada por el equipo):** la alarma se creó el 9 dic a las 17:45 (con el `apply` del run #7), pasó de OK a ALARM el 10 dic a las 13:04:25 y volvió a OK a las 13:17:25. Estuvo 13 min en ALARM. Se provocaron errores repetidos hasta cerca de las 13:10, así que no es un tiempo de recuperación real. En cada cambio de estado se ejecutó la acción de SNS. Fuente: pestaña *History* de la alarma en CloudWatch.

## Mejora propuesta

**Qué.** Antes de abrir un PR de infraestructura, correr en local `terraform fmt -check`, `terraform init -backend=false` y `terraform validate`, y agregar a la plantilla del PR una lista de requisitos de AWS (bucket de estado, variables `AWS_TERRAFORM_ROLE_ARN` y `AWS_REGION`, trust policy) que el integrante con la cuenta confirma antes del primer run. Además, activar la protección de la rama `main` para exigir una aprobación y el check «Infraestructura (Terraform)» en verde.

**Por qué.** 3 de los 5 runs de PR fallaron (60 %) y el primer cambio tardó 39 h 39 min en llegar a `main`, con 21 h entre abrir el PR y mergearlo. El commit `f38cf5c` (corregir bucket de estado y nombres de variables) indica que parte de los fallos eran de configuración y se descubrieron en CI y no antes. Ningún fallo llegó a `main` (tasa de fallos de 0 %), así que el `plan` cumple su función, pero cada ronda en rojo añade espera. El segundo cambio, con la lista de verificación ya resuelta, tardó 3 h 44 min. La protección de rama además hace obligatoria la regla de que todo entra por PR aprobado.

**Cómo se mediría.** Que baje la proporción de runs de PR en rojo y el lead time de los cambios siguientes.

## Limitaciones

- Con 2 despliegues, los promedios no son estadísticamente útiles. Se reportan también los valores de cada cambio.
- Los números se actualizan al final del proyecto, con el cambio de la demo.