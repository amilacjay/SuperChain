# SuperChain Helm Chart

## Prerequisites

- Kubernetes 1.28+
- Helm 3.14+
- NGINX Ingress Controller
- Kafka, Redis, PostgreSQL (×3) deployed in the cluster (or use the provided infra manifests)

## Quick Start

### Add required secrets before installing

```bash
# Create namespace
kubectl create namespace superchain

# Create RSA public key secret for API Gateway
kubectl create secret generic superchain-api-gateway-jwt \
  --from-file=JWT_PUBLIC_KEY=keys/dev-public.pem \
  -n superchain
```

### Install (dev environment)

```bash
helm install superchain ./helm/superchain \
  --namespace superchain \
  --create-namespace \
  --values helm/superchain/values-dev.yaml \
  --set services.orderService.image.tag=latest \
  --set services.inventoryService.image.tag=latest \
  --set services.notificationService.image.tag=latest \
  --set services.apiGateway.image.tag=latest
```

### Install (production)

```bash
helm install superchain ./helm/superchain \
  --namespace superchain \
  --create-namespace \
  --values helm/superchain/values-prod.yaml \
  --set image.tag=$IMAGE_TAG \
  --set orderService.datasource.url="jdbc:postgresql://prod-pg:5432/orderdb" \
  --set orderService.datasource.username="$ORDER_DB_USER" \
  --set orderService.datasource.password="$ORDER_DB_PASS" \
  --set inventoryService.datasource.url="jdbc:postgresql://prod-pg:5432/inventorydb" \
  --set inventoryService.datasource.username="$INV_DB_USER" \
  --set inventoryService.datasource.password="$INV_DB_PASS" \
  --set notificationService.datasource.url="jdbc:postgresql://prod-pg:5432/notificationdb" \
  --set notificationService.datasource.username="$NOTIF_DB_USER" \
  --set notificationService.datasource.password="$NOTIF_DB_PASS"
```

### Upgrade

```bash
helm upgrade superchain ./helm/superchain \
  --namespace superchain \
  --values helm/superchain/values-prod.yaml \
  --set image.tag=$NEW_IMAGE_TAG \
  --wait \
  --timeout 5m
```

### Upgrade with specific image (CI/CD pattern)

```bash
helm upgrade --install superchain ./helm/superchain \
  --namespace superchain \
  --values helm/superchain/values-dev.yaml \
  --set image.tag=${{ GITHUB_SHA }} \
  --wait \
  --timeout 5m
```

### Uninstall

```bash
helm uninstall superchain -n superchain
```

## Configuration

| Parameter | Description | Default |
|---|---|---|
| `replicaCount` | Default replica count for all services | `2` |
| `image.tag` | Default image tag for all services | `latest` |
| `image.pullPolicy` | Image pull policy | `IfNotPresent` |
| `kafka.bootstrapServers` | Kafka bootstrap servers | `kafka.superchain.svc.cluster.local:9092` |
| `redis.host` | Redis host | `redis.superchain.svc.cluster.local` |
| `zipkin.endpoint` | Zipkin endpoint | `http://zipkin.superchain.svc.cluster.local:9411/api/v2/spans` |
| `ingress.host` | Ingress hostname | `api.superchain.local` |
| `autoscaling.enabled` | Enable HPA for all services | `false` |
| `autoscaling.minReplicas` | HPA minimum replicas | `2` |
| `autoscaling.maxReplicas` | HPA maximum replicas | `10` |
| `autoscaling.targetCPUUtilizationPercentage` | HPA CPU target | `70` |

## Values Files

| File | Purpose |
|---|---|
| `values.yaml` | Base defaults (2 replicas, full resources) |
| `values-dev.yaml` | Dev overrides (1 replica, reduced resources, DEBUG logging) |
| `values-prod.yaml` | Prod overrides (3 replicas, larger resources, HPA enabled) |

## Verify Deployment

```bash
# Check all pods are running
kubectl get pods -n superchain

# Check services
kubectl get svc -n superchain

# Check ingress
kubectl get ingress -n superchain

# Tail logs from order-service
kubectl logs -f deployment/superchain-order-service -n superchain

# Port-forward API Gateway locally
kubectl port-forward svc/superchain-api-gateway 8080:80 -n superchain
```
