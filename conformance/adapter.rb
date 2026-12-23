# frozen_string_literal: true

require "liquid/spec/cli/adapter_dsl"

LiquidSpec.setup do |ctx|
  require "liquid"
  require "liquid/spec/json_rpc/adapter"

  command = LiquidSpec.cli_options.fetch(:command)
  ctx[:adapter] = Liquid::Spec::JsonRpc::Adapter.new(command, timeout: 5)
  ctx[:adapter].start
  at_exit { ctx[:adapter]&.shutdown }
end

LiquidSpec.configure do |config|
  config.error_modes = [:strict2]
  config.render_error_modes = [:raise, :inline]
  # Capabilities outside this initial engine/transport target, not failed-spec exclusions.
  config.missing_features = [
    :ruby_types, :ruby_drops, :drop_class_output,
    :self_environment_shadowing, :binary_data, :template_factory,
    :shopify_tags, :shopify_objects, :shopify_filters, :shopify_includes,
    :shopify_blank, :shopify_error_handling, :shopify_error_format,
    :shopify_string_access,
  ]
end

LiquidSpec.compile do |ctx, source, options|
  ctx[:adapter].spec_context = ctx
  ctx[:template_id] = ctx[:adapter].compile(source, options)
end

LiquidSpec.render do |ctx, environment, options|
  ctx[:adapter].spec_context = ctx
  ctx[:adapter].render(ctx[:template_id], environment, options)
end
