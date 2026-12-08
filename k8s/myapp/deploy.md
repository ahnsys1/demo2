# Nasazení projektu myapp (`myapp-jpa-server` + `myapp-client`) do Kubernetes

Kubernetes manifesty se nacházejí v tomto adresáři (`k8s/myapp/`) a nasazují `postgres`, `rabbitmq`, `keycloak`, `myapp-jpa-server` a `myapp-client` do namespace `myapp`.

## Rychlé nasazení (Kustomize)

Všechny manifesty lze nasadit najednou přes `kustomization.yaml`:

```bash
kubectl apply -k .
```

## Pořadí ručního spuštění jednotlivých manifest souborů

Pokud manifesty aplikuješ ručně po jednom, dodrž následující pořadí podle závislostí:

1. **Namespace** *(musí existovat jako první, všechny ostatní zdroje patří do `myapp`)*
   - `namespace.yaml`
   ```bash
   kubectl apply -f namespace.yaml
   ```

2. **Konfigurace a tajné údaje** *(před startem infrastruktury i aplikací)*
   - `configmap.yaml`
   - `secret.yaml`
   ```bash
   kubectl apply -f configmap.yaml -f secret.yaml
   ```

3. **Infrastrukturní služby** *(PostgreSQL, RabbitMQ a Keycloak – `myapp-jpa-server` je vyžaduje při startu)*
   - `postgres.yaml`
   - `rabbitmq.yaml`
   - `keycloak.yaml`
   ```bash
   kubectl apply -f postgres.yaml -f rabbitmq.yaml -f keycloak.yaml
   kubectl -n myapp rollout status statefulset/postgres
   kubectl -n myapp rollout status statefulset/rabbitmq
   kubectl -n myapp rollout status deployment/keycloak
   ```

4. **Backend (`myapp-jpa-server` – `stable` + `canary`)** *(vytvoří Deploymenty `myapp-jpa-server-stable`, `myapp-jpa-server-canary` a Services `backend`, `backend-stable`, `backend-canary` na portu `9090`)*
   - `myapp-jpa-server.yaml`
   ```bash
   kubectl apply -f myapp-jpa-server.yaml
   kubectl -n myapp rollout status deployment/myapp-jpa-server-stable
   kubectl -n myapp rollout status deployment/myapp-jpa-server-canary
   ```

5. **Frontend (`myapp-client` – `stable` + `canary`)** *(NGINX SPA + reverse proxy na `backend:9090` s přeposíláním hlavičky `X-Canary`)*
   - `myapp-client.yaml`
   ```bash
   kubectl apply -f myapp-client.yaml
   kubectl -n myapp rollout status deployment/myapp-client-stable
   kubectl -n myapp rollout status deployment/myapp-client-canary
   ```

6. **Ingress (NGINX canary)** *(nakonec, pokud nepoužíváš Istio Gateway; rozděluje provoz `90 % stable / 10 % canary` + hlavička `X-Canary: always`)*
   - `ingress.yaml`
   ```bash
   kubectl apply -f ingress.yaml
   ```

## Nasazení s Istio Service Mesh + Canary

Istio manifesty jsou oddělené v `../../istio/myapp/` (`Gateway`, `DestinationRule` se subsety `stable`/`canary`, `VirtualService` `90/10` + `X-Canary: always` pro `myapp-client` i interní `backend`, `PeerAuthentication STRICT`, `AuthorizationPolicy`, `Telemetry`):

```bash
kubectl apply -f ../../istio/myapp/namespace-injection.yaml
kubectl apply -k .
kubectl apply -k ../../istio/myapp/
```

## Kontrola stavu nasazení

```bash
kubectl -n myapp get pods,svc,ingress,gateway,virtualservice,destinationrule
```
