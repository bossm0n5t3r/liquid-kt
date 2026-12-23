# frozen_string_literal: true

require "fileutils"
require "json"
require "open3"
require "optparse"
require "rbconfig"
require "shellwords"

# Specs and runner reports contain UTF-8 regardless of the caller's locale (e.g. unset LANG).
Encoding.default_external = Encoding::UTF_8
# The runner is a separate Ruby process, so it needs the same default; RUBYOPT keeps Bundler's setup.
runner_env = { "RUBYOPT" => [ENV["RUBYOPT"], "-EUTF-8"].compact.reject(&:empty?).join(" ") }

options = { suite: "basics" }
OptionParser.new do |parser|
  parser.on("--java PATH") { |value| options[:java] = value }
  parser.on("--classpath PATH") { |value| options[:classpath] = value }
  parser.on("--report PATH") { |value| options[:report] = value }
  parser.on("--suite NAME") { |value| options[:suite] = value }
  parser.on("--gate PATH") { |value| options[:gate] = value }
end.parse!
[:java, :classpath, :report].each { |key| abort "Missing --#{key}" unless options[key] }

required = if options[:gate]
             File.readlines(options[:gate], chomp: true).map(&:strip).reject { |line| line.empty? || line.start_with?("#") }
           end
if required && (required.empty? || required.uniq != required)
  abort "Required specs must contain a nonempty list of unique exact names"
end

server_command = Shellwords.join([
                                   options[:java], "-cp", options[:classpath], "com.m0n5t3r.boss.liquid.spec.LiquidSpecServerKt",
                                 ])
command = [
  RbConfig.ruby, Gem.bin_path("liquid-spec", "liquid-spec"), "run",
  File.join(__dir__, "adapter.rb"), "--command", server_command,
  "--suite", options[:suite], "--json", "--list-passed", "--no-max-failures",
]
command.concat(["--name", "\\A(?:#{required.map { |name| Regexp.escape(name) }.join('|')})\\z"]) if required
stdout, stderr, status = Open3.capture3(runner_env, *command)
FileUtils.mkdir_p(File.dirname(options[:report]))
File.write(options[:report], stdout)
warn stderr unless stderr.empty?

begin
  result = JSON.parse(stdout)
  totals = result.fetch("totals")
  counts = %w[passed failed errors].map { |key| Integer(totals.fetch(key)) }
  abort "Runner selected no specs; check suite and capability declarations" if counts.sum.zero?
  abort "Runner terminated abnormally (#{status.inspect}); see #{options[:report]}" unless [0, 1].include?(status.exitstatus)
  puts "liquid-spec #{options[:suite]}: #{counts[0]} passed, #{counts[1]} failed, #{counts[2]} errors"
  puts "Complexity level cleared: #{result.fetch('max_complexity_reached')}/#{result.fetch('max_possible_complexity')} (selected scope only)"
  puts "Missing features: #{result.fetch('missing_features').join(', ')}"
  puts "Report: #{options[:report]}"

  if required
    # The runner decorates explicitly mode-selected cases after filtering their base names.
    exercised = (result.fetch("passed", []) + result.fetch("failures", [])).map do |entry|
      entry.fetch("name").delete_suffix(" [error_mode=strict2]")
    end
    # A name some specs share is listed once; every spec with it runs and must pass.
    abort "Required spec selection changed: expected #{required.inspect}, exercised #{exercised.uniq.inspect}" unless exercised.uniq.sort == required.sort
    unless status.success? && result.fetch("status") == "success" && counts[1].zero? && counts[2].zero?
      result.fetch("failures", []).each do |failure|
        warn "#{failure.fetch('name')}: expected #{failure['expected'].inspect}; actual #{failure['actual'].inspect}; error #{failure['error'].inspect}"
      end
      abort "Required Liquid compatibility gate failed"
    end
  elsif !status.success?
    puts "Report-only run: incompatibilities are recorded, not accepted by the required gate."
  end
rescue JSON::ParserError, KeyError, ArgumentError, TypeError => error
  abort "Invalid runner report: #{error.message}; see #{options[:report]}"
end
