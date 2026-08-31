create table if not exists agent_documents (
  id uuid primary key,
  api_version text not null,
  kind text not null,
  name text not null,
  version integer not null,
  description text,
  pattern text not null check (pattern in ('bdi', 'blackboard', 'debate', 'goap', 'p2p', 'voting', 'workflow')),
  yaml_sha256 char(64) not null,
  source_path text,
  raw_yaml text not null,
  document_json jsonb not null,
  status text not null default 'ACTIVE' check (status in ('ACTIVE', 'SUPERSEDED', 'DELETED')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (name, version)
);

create index if not exists idx_agent_documents_pattern on agent_documents (pattern);
create index if not exists idx_agent_documents_status on agent_documents (status);
create index if not exists idx_agent_documents_document_json on agent_documents using gin (document_json);

create table if not exists agent_document_resources (
  id uuid primary key,
  agent_id uuid not null references agent_documents(id) on delete cascade,
  resource_type text not null check (resource_type in ('agent', 'rag', 'node')),
  resource_key text not null,
  resource_ref text,
  definition_json jsonb not null,
  created_at timestamptz not null default now(),
  unique (agent_id, resource_type, resource_key)
);

create index if not exists idx_agent_document_resources_agent_id on agent_document_resources (agent_id);
create index if not exists idx_agent_document_resources_definition_json on agent_document_resources using gin (definition_json);

create table if not exists agent_document_dependencies (
  id uuid primary key,
  agent_id uuid not null references agent_documents(id) on delete cascade,
  dependency_type text not null check (dependency_type in ('agent', 'rag', 'node')),
  dependency_key text not null,
  dependency_ref text,
  created_at timestamptz not null default now()
);

create index if not exists idx_agent_document_dependencies_agent_id on agent_document_dependencies (agent_id);
