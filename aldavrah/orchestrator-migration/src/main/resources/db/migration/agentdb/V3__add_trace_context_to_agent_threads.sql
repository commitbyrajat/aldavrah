alter table agent_threads
  add column if not exists traceparent text,
  add column if not exists tracestate text;

