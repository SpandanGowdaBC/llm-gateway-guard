CREATE TABLE IF NOT EXISTS default.usage_events (
    topic String,
    partition_id Int32,
    offset_id Int64,
    tenant_id String,
    occurred_at_ms Int64,
    input_tokens UInt32,
    output_tokens UInt32,
    blocked UInt8,
    estimated_cost Decimal(18, 4)
)
ENGINE = MergeTree
ORDER BY (tenant_id, topic, partition_id, offset_id);
