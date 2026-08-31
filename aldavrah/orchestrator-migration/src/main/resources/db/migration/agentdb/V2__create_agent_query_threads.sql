create table if not exists agent_threads (
  id uuid primary key,
  agent_id uuid not null references agent_documents(id),
  query text not null,
  status text not null default 'QUEUED' check (status in ('QUEUED', 'SCHEDULED', 'RUNNING', 'COMPLETED', 'FAILED')),
  job_id text,
  error text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_agent_threads_agent_id on agent_threads (agent_id);
create index if not exists idx_agent_threads_status on agent_threads (status);

create table if not exists thread_responses (
  id uuid primary key,
  thread_id uuid not null unique references agent_threads(id) on delete cascade,
  response_text text not null,
  response_json jsonb not null,
  created_at timestamptz not null default now()
);

create index if not exists idx_thread_responses_thread_id on thread_responses (thread_id);
