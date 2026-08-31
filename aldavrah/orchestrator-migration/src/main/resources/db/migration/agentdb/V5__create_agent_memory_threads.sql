create table if not exists agent_memory_threads (
  memory_id text primary key,
  messages_json jsonb not null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_agent_memory_threads_messages_json on agent_memory_threads using gin (messages_json);
