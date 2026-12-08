# Nasazení projektu Lístek do Kubernetes

Kubernetes manifesty se nacházejí v tomto adresáři (`k8s/listek/`) a nasazují všechny komponenty (`listek-backend`, `listek-admin`, `listek-frontend`, `listek-manager` a `postgres`) do namespace `listek`.

## Rychlé nasazení (Kustomize)

Všechny manifesty lze nasadit najednou přes `kustomization.yaml`:

```bash
kubectl apply -k .
```

## Pořadí ručního spuštění jednotlivých manifest souborů

Pokud manifesty aplikuješ ručně po jednom, dodrž následující pořadí podle závislostí:

1. **Namespace** *(musí existovat jako první, všechny ostatní zdroje patří do `listek`)*
   - `namespace.yaml`
   ```bash
   kubectl apply -f namespace.yaml
   ```

2. **Konfigurace a tajné údaje** *(před startem databáze a aplikačních podů)*
   - `configmap.yaml`
   - `secret.yaml`
   ```bash
   kubectl apply -f configmap.yaml -f secret.yaml
   ```

3. **Databáze PostgreSQL** *(vyžadována pro `listek-backend` a `listek-admin`)*
   - `postgres.yaml`
   ```bash
   kubectl apply -f postgres.yaml
   kubectl -n listek rollout status statefulset/postgres
   ```

4. **Backendové služby** *(`listek-admin` závisí na `listek-backend`, proto spusť nejprve `listek-backend`)*
   - `listek-backend.yaml`
   - `listek-admin.yaml`
   ```bash
   kubectl apply -f listek-backend.yaml
   kubectl -n listek rollout status deployment/listek-backend

   kubectl apply -f listek-admin.yaml
   kubectl -n listek rollout status deployment/listek-admin
   ```

5. **Frontendové aplikace** *(napojují se na `listek-backend:8080` a `listek-admin:8090`)*
   - `listek-frontend.yaml`
   - `listek-manager.yaml`
   ```bash
   kubectl apply -f listek-frontend.yaml -f listek-manager.yaml
   kubectl -n listek rollout status deployment/listek-frontend
   kubectl -n listek rollout status deployment/listek-manager
   ```

6. **Ingress** *(nakonec, jakmile běží všechny Services)*
   - `ingress.yaml`
   ```bash
   kubectl apply -f ingress.yaml
   ```

## Kontrola stavu nasazení

```bash
kubectl -n listek get pods,svc,ingress
```
