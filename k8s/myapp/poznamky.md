K8S i Istio konfigurace pro **myapp** (`myapp-client` + `myapp-jpa-server`) jsou nyní připravené s plnou podporou **Canary deploymentu** a validované přes `kubectl kustomize`.

### 1. Kubernetes manifesty (`k8s/myapp`)
- **`myapp-jpa-server.yaml`**
  - `Deployment/myapp-jpa-server-stable` (`replicas: 2`, `track: stable`, `version: v1`, image `myapp-jpa-server:stable`)
  - `Deployment/myapp-jpa-server-canary` (`replicas: 1`, `track: canary`, `version: v2`, image `myapp-jpa-server:canary`)
  - Services: sdílená `backend` (`app: myapp-jpa-server`, pro Istio subsety a NGINX upstream), `backend-stable` a `backend-canary` (port `9090`).
- **`myapp-client.yaml`**
  - `ConfigMap/myapp-client-nginx` – upraveno o `proxy_set_header X-Canary $http_x_canary;` v `/api/`, `/ws/`, `/ws2`, `/ws2/`, aby hlavička pro canary prošla end-to-end z frontendu až do backendu.
  - `Deployment/myapp-client-stable` (`replicas: 2`, `track: stable`, `version: v1`, image `myapp-client:stable`)
  - `Deployment/myapp-client-canary` (`replicas: 1`, `track: canary`, `version: v2`, image `myapp-client:canary`)
  - Services: sdílená `myapp-client`, `myapp-client-stable` a `myapp-client-canary` (port `80`).
- **`ingress.yaml`**
  - `myapp-ingress-stable` (`myapp.local` → `myapp-client-stable`, `keycloak.myapp.local` → `keycloak`) + `myapp-ingress-canary` (`10 %` váha + hlavička `X-Canary: always` → `myapp-client-canary`).
- **`deploy.md`** – aktualizováno o canary rollout příkazy pro K8S i Istio.

### 2. Istio Service Mesh konfigurace (`istio/myapp`)
- **`destination-rules.yaml`** – přidány subsety `stable` (`track: stable`) a `canary` (`track: canary`) pro `myapp-client` i `backend` (`myapp-jpa-server`), společně s `ISTIO_MUTUAL` mTLS, connection poolem a `outlierDetection`.
- **`virtual-services.yaml`** – canary směrování `90 % stable / 10 % canary` + přímé směrování na `canary` při hlavičce `X-Canary: always` jak na vstupu (`myapp.local` → `myapp-client`), tak interně v meshi (`backend` → `myapp-jpa-server`).
- Spolu s `namespace-injection.yaml`, `gateway.yaml`, `security.yaml`, `telemetry.yaml` a `kustomization.yaml`.

### Nasazení
```bash
kubectl apply -f /home/jan/Desktop/demo-projects/istio/myapp/namespace-injection.yaml
kubectl apply -k /home/jan/Desktop/demo-projects/k8s/myapp
kubectl apply -k /home/jan/Desktop/demo-projects/istio/myapp
```