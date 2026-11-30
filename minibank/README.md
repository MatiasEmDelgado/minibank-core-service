# MiniBank Backend API

[![MiniBank Backend CI](https://github.com/MatiasEmDelgado/minibankback/actions/workflows/ci.yml/badge.svg)](https://github.com/MatiasEmDelgado/minibankback/actions/workflows/ci.yml)
![Java](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.x-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)
![MongoDB](https://img.shields.io/badge/MongoDB-7-47A248?logo=mongodb&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Multi--Stage-2496ED?logo=docker&logoColor=white)

API REST transaccional para la plataforma bancaria **MiniBank**, diseñada con persistencia políglota (PostgreSQL para consistencia ACID en saldos y movimientos + MongoDB para auditoría asíncrona mediante eventos de dominio), control de idempotencia en transferencias, seguridad stateless con JWT y despliegue contenedorizado con Docker Compose.

Frontend asociado: **[MatiasEmDelgado/minibankfront](https://github.com/MatiasEmDelgado/minibankfront)**

---

## Arquitectura

```text
┌───────────────────────────┐        HTTP / JSON (JWT + Idempotency-Key)
│   MiniBank Frontend       │ ───────────────────────────────────────────┐
│   React + Nginx (:3000)   │                                            ▼
└───────────────────────────┘                          ┌───────────────────────────────────┐
                                                       │   MiniBank Backend API (:8080)    │
                                                       │   Spring Boot 3 / Spring Security │
                                                       └─────────┬───────────────┬─────────┘
                                                                 │               │
                                          JPA / Flyway (ACID)    │               │ Spring Events (Async)
                                                                 ▼               ▼
                                                     ┌───────────────────┐ ┌───────────────────┐
                                                     │   PostgreSQL 16   │ │     MongoDB 7     │
                                                     │ Cuentas y Saldos  │ │  Logs Auditoría   │
                                                     └───────────────────┘ └───────────────────┘