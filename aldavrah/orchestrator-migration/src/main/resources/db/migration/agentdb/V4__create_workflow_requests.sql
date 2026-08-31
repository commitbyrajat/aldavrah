create table if not exists aldavrah_workflow_requests (
  id uuid primary key,
  workflow_name text not null,
  workflow_path text not null,
  workflow_yaml text not null,
  rag_path text not null,
  rag_yaml text not null,
  agent_path text not null,
  agent_yaml text not null,
  status text not null check (status in ('ENQUEUED', 'SCHEDULED', 'RUNNING', 'COMPLETED', 'FAILED')),
  job_id text,
  result_json jsonb,
  error text,
  traceparent text,
  tracestate text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_aldavrah_workflow_requests_workflow_name on aldavrah_workflow_requests (workflow_name);
create index if not exists idx_aldavrah_workflow_requests_status on aldavrah_workflow_requests (status);
create index if not exists idx_aldavrah_workflow_requests_job_id on aldavrah_workflow_requests (job_id);
