Booking rooms (AirBnB-подобный прототип)

Стек:
- MongoDB — хранение клиентов/комнат/броней
- Hazelcast — распределённая блокировка на окно оплаты
- OpenSearch — поиск (текст + свободные даты)
- Spring Boot (Kotlin) — API

---

0) Что нужно на машине

- Docker + Docker Compose
- `curl`
- `python3` (для вытаскивания id из JSON, чтобы не копировать руками)

Проверка:
```bash
docker --version
docker compose version
curl --version
python3 --version
```

---

1) Запуск

Из папки с `docker-compose.yml`:

```bash
docker compose down -v --remove-orphans
docker compose up -d --build
docker compose ps -a
```

OpenSearch должен отвечать

```bash
curl -v --max-time 3 http://localhost:9200
```

Ожидаемо: `HTTP/1.1 200 OK` и JSON (cluster_name/version и т.п.).

---

2) Быстрая проверка: Mongo / OpenSearch / сервис

OpenSearch:
```bash
curl -s -o /dev/null -w "opensearch %{http_code}\n" http://localhost:9200
```

Mongo:
```bash
docker exec -it mongo mongosh --quiet --eval 'db.runCommand({ ping: 1 })'
```

Сервис:
```bash
curl -s -o /dev/null -w "service %{http_code}\n" http://localhost:8080/actuator/health
```

---

3) Минимальный функциональный прогон (один инстанс)

> Важно: сервис генерирует id сам.
> Поэтому в бронировании должен использоваться id из ответа на создание комнаты/клиента.

```bash
export PORT=8080
```

Создать клиента:
```bash
CLIENT_ID=$(curl -s -X POST http://localhost:${PORT}/api/clients \
  -H 'Content-Type: application/json' \
  -d '{"name":"Ivan Petrov"}' \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)["id"])')

echo "CLIENT_ID=$CLIENT_ID"
```

Создать комнату:
```bash
ROOM_ID=$(curl -s -X POST http://localhost:${PORT}/api/rooms \
  -H 'Content-Type: application/json' \
  -d '{"address":"Amsterdam, Center","description":"Cozy studio near metro","attrs":{"wifi":true,"beds":1,"price":100}}' \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)["id"])')

echo "ROOM_ID=$ROOM_ID"
```

Предбронь:
```bash
BOOKING_ID=$(curl -s -X POST http://localhost:${PORT}/api/bookings/prebook \
  -H 'Content-Type: application/json' \
  -d "{\"roomId\":\"${ROOM_ID}\",\"clientId\":\"${CLIENT_ID}\",\"dateFrom\":\"2026-04-01\",\"dateTo\":\"2026-04-03\"}" \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)["id"])')

echo "BOOKING_ID=$BOOKING_ID"
```

Оплата:
```bash
curl -s -X POST http://localhost:${PORT}/api/bookings/${BOOKING_ID}/pay
echo
```

Проверка в Mongo (статус должен быть `PAID`):
```bash
docker exec -it mongo mongosh booking --quiet --eval \
  "printjson(db.bookings.findOne({_id:'${BOOKING_ID}'}))"
```

---

4) Hazelcast: проверка распределённой блокировки

4.1 Масштабирование до 3 инстансов

Если в compose у `booking-service` стоит динамический порт (`ports: - "8080"`), то можно:

```bash
docker compose up -d --scale booking-service=3 booking-service
```

Посмотреть какие порты выдал Docker:
```bash
docker ps --format "table {{.Names}}\t{{.Ports}}\t{{.Status}}" | grep booking-service
```

Дальше задаём переменные (необходимо подставить полученные порты):
```bash
export P1=56191
export P2=56189
export P3=56190
```

Health на всех трёх:
```bash
curl -s -o /dev/null -w "P1 %{http_code}\n" http://localhost:${P1}/actuator/health
curl -s -o /dev/null -w "P2 %{http_code}\n" http://localhost:${P2}/actuator/health
curl -s -o /dev/null -w "P3 %{http_code}\n" http://localhost:${P3}/actuator/health
```

4.2 Lock-тест (prebook на P1 -> повтор на P2)

Создаём тестовые данные через P1:
```bash
CLIENT_ID=$(curl -s -X POST http://localhost:${P1}/api/clients \
  -H 'Content-Type: application/json' \
  -d '{"name":"Lock Test User"}' \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)["id"])')

ROOM_ID=$(curl -s -X POST http://localhost:${P1}/api/rooms \
  -H 'Content-Type: application/json' \
  -d '{"address":"Amsterdam, Center","description":"Hazelcast lock demo","attrs":{"wifi":true}}' \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)["id"])')
```

Предбронь на P1 (должна пройти):
```bash
curl -s -X POST http://localhost:${P1}/api/bookings/prebook \
  -H 'Content-Type: application/json' \
  -d "{\"roomId\":\"${ROOM_ID}\",\"clientId\":\"${CLIENT_ID}\",\"dateFrom\":\"2026-04-01\",\"dateTo\":\"2026-04-03\"}"
echo
```

Та же предбронь на P2 (должна отказать — комната забронирована):
```bash
curl -s -X POST http://localhost:${P2}/api/bookings/prebook \
  -H 'Content-Type: application/json' \
  -d "{\"roomId\":\"${ROOM_ID}\",\"clientId\":\"${CLIENT_ID}\",\"dateFrom\":\"2026-04-01\",\"dateTo\":\"2026-04-03\"}"
echo
```

---

5) Тест отказоустойчивости

5.1 Убить один инстанс booking-service

Список:
```bash
docker ps --format "table {{.Names}}\t{{.Ports}}\t{{.Status}}" | grep booking-service
```

Убить один (например, второй):
```bash
docker kill airbnb-booking-distributed-2-booking-service-2
```

Проверить, что оставшиеся отвечают:
```bash
curl -s -o /dev/null -w "P1 %{http_code}\n" http://localhost:${P1}/actuator/health
curl -s -o /dev/null -w "P3 %{http_code}\n" http://localhost:${P3}/actuator/health
```

И ещё раз можно сделать lock-тест на живом инстансе — блокировка должна по-прежнему работать.

5.2 Убить один узел Hazelcast

```bash
docker ps --format "table {{.Names}}\t{{.Status}}" | grep hazelcast
docker kill hazelcast1
```

Проверить сервис:
```bash
curl -s -o /dev/null -w "P1 %{http_code}\n" http://localhost:${P1}/actuator/health
```

И повторить lock-тест — при живом `hazelcast2` всё продолжит работать.

---

6) Фиксация состояния для отчёта

```bash
docker compose ps -a
docker ps --format "table {{.Names}}\t{{.Image}}\t{{.Status}}\t{{.Ports}}" | grep -E "booking-service|hazelcast|opensearch|mongo"
```