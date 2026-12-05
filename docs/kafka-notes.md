# Kafka Notes (Day 10)

## What I Built Today
- Added `docker-compose.yml` running a single Apache Kafka broker (`apache/kafka:4.1.2`) in **KRaft mode** (no ZooKeeper).
- Exposed port `9092` to Windows (`localhost:9092`) and mounted a persistent Docker volume (`kafka_data` at `/var/lib/kafka/data`).
- Created the `usage-events` topic (1 partition, replication factor 1) and verified live producer-to-consumer streaming across two PowerShell windows.
- Proved persistence by stopping and restarting the container, confirming messages survived on disk and replaying them from offset `0`.

## PowerShell Commands Used

```powershell
# 1. Start Kafka in the background, check status, and inspect logs
docker compose up -d
docker ps
docker logs --tail 25 llm-gateway-kafka

# 2. Create the usage-events topic with 1 partition
docker exec llm-gateway-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --create --topic usage-events --partitions 1 --replication-factor 1

# 3. List and describe topics
docker exec llm-gateway-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list
docker exec llm-gateway-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --describe --topic usage-events

# 4. Start a console consumer (Window 1 — waits for new messages)
docker exec -it llm-gateway-kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic usage-events

# 5. Start a console producer (Window 2 — type messages + Enter)
docker exec -it llm-gateway-kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 --topic usage-events

# 6. Replay all stored messages from the beginning
docker exec -it llm-gateway-kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic usage-events --from-beginning

# 7. Persistence test: stop and restart container
docker compose stop
docker compose start
```

## Three Concepts (In My Own Words)
1. **Topic vs. Partition:** A topic is a group of the same type of events (like `usage-events`), while a partition is one numbered storage lane inside that topic where messages stay in order.
2. **Advertised Listener (`KAFKA_ADVERTISED_LISTENERS`):** The "business card" address Kafka hands back to clients after connecting. For our Spring app on Windows to connect later, it must say `localhost:9092` instead of an internal Docker name.
3. **Offset & Disk Persistence:** Kafka saves past messages onto our Docker disk volume (`kafka_data`), so they survive container restarts. The **offset** is the position number (`0, 1, 2...`) of each message in the partition; without `--from-beginning` a consumer starts at the latest offset (0 old messages), while `--from-beginning` rewinds to offset `0` and replays everything saved on disk.
