# Networking and local addresses

Kubernetes allocates the internal addresses shown by kubectl. A Service receives a virtual ClusterIP from the cluster's service range. A Pod receives an address from the cluster's pod network through the CNI plugin. Recreating a Pod can change its address. Applications use stable Kubernetes DNS names.

| Address or port | Meaning |
|---|---|
| 127.0.0.1 | The user's machine, used by local port-forward listeners |
| 10.96.x.x, 10.103.x.x, and 10.109.x.x in this cluster | Internal Service ClusterIP addresses allocated by Kubernetes |
| 10.244.x.x in this cluster | Pod addresses allocated by the pod network |
| 8080 | Application container port |
| 3306 | MySQL container port |
| 8200 | Vault HTTPS API and UI port |
| 18080 or 18202 | Selected local port-forward ports, configurable by the caller |

A name such as task-manager-vault.vault.svc identifies service task-manager-vault in namespace vault. CoreDNS resolves it to the service address. The full form ends with svc.cluster.local. The API uses mysql.task-manager-db.svc.cluster.local for its database. MySQL is a headless Service, so that name resolves directly to its Pod address.

```mermaid
flowchart LR
    Browser[Browser on localhost] --> Forward[kubectl port-forward]
    Forward --> UI[Vault UI Service in vault namespace]
    UI --> Vault[Vault server]
    API[API in task-manager namespace] --> Vault
    API --> MySQL[MySQL in task-manager-db namespace]
```

Port forwarding binds a listener on the local computer and tunnels traffic through the selected Kubernetes API server to a Pod. For example, `18202:8200` means local port 18202 reaches container port 8200. The private Service IP is used inside Kubernetes. A ClusterIP service has no public internet address.

The Minikube Docker driver also maps the Kubernetes API to a dynamically allocated localhost port. That port can change when the profile restarts, and Minikube updates the kubeconfig context.

All commands for this work specify `--context task-manager`. Namespace boundaries organize resources and access rules. Network isolation requires explicit NetworkPolicy configuration when workloads need additional traffic restrictions.
