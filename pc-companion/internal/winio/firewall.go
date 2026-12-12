package winio

import (
	"fmt"
	"os/exec"
	"runtime"
	"strconv"
	"strings"
)

const FirewallRuleName = "c7c9d5 Companion Sync Hub"

// FirewallResult describes the outcome of provisioning a Windows Firewall inbound rule.
type FirewallResult struct {
	Provisioned bool   `json:"provisioned"`
	RuleName    string `json:"ruleName"`
	Port        int    `json:"port"`
	Command     string `json:"command"`
	Output      string `json:"output"`
}

// ProvisionFirewallRule ensures an inbound TCP firewall rule exists for the given port on Windows.
func ProvisionFirewallRule(port int) (FirewallResult, error) {
	if port <= 0 || port > 65535 {
		return FirewallResult{}, fmt.Errorf("invalid port: %d", port)
	}
	portStr := strconv.Itoa(port)
	cmdPreview := fmt.Sprintf(`netsh advfirewall firewall add rule name="%s" dir=in action=allow protocol=TCP localport=%s`, FirewallRuleName, portStr)

	if runtime.GOOS != "windows" {
		return FirewallResult{
			Provisioned: false,
			RuleName:    FirewallRuleName,
			Port:        port,
			Command:     cmdPreview,
			Output:      "Windows Firewall provisioning is only applicable on Windows.",
		}, nil
	}

	// Check if rule already exists first
	checkCmd := exec.Command("netsh", "advfirewall", "firewall", "show", "rule", fmt.Sprintf("name=%s", FirewallRuleName))
	if out, err := checkCmd.CombinedOutput(); err == nil && strings.Contains(string(out), FirewallRuleName) {
		// Update port on existing rule
		setCmd := exec.Command("netsh", "advfirewall", "firewall", "set", "rule",
			fmt.Sprintf("name=%s", FirewallRuleName),
			"new",
			fmt.Sprintf("localport=%s", portStr),
			"enable=yes",
		)
		setOut, setErr := setCmd.CombinedOutput()
		if setErr != nil {
			return FirewallResult{
				Provisioned: false,
				RuleName:    FirewallRuleName,
				Port:        port,
				Command:     cmdPreview,
				Output:      strings.TrimSpace(string(setOut)),
			}, fmt.Errorf("update firewall rule (may require Administrator): %w", setErr)
		}
		return FirewallResult{
			Provisioned: true,
			RuleName:    FirewallRuleName,
			Port:        port,
			Command:     cmdPreview,
			Output:      strings.TrimSpace(string(setOut)),
		}, nil
	}

	addCmd := exec.Command("netsh", "advfirewall", "firewall", "add", "rule",
		fmt.Sprintf("name=%s", FirewallRuleName),
		"dir=in",
		"action=allow",
		"protocol=TCP",
		fmt.Sprintf("localport=%s", portStr),
	)
	out, err := addCmd.CombinedOutput()
	if err != nil {
		return FirewallResult{
			Provisioned: false,
			RuleName:    FirewallRuleName,
			Port:        port,
			Command:     cmdPreview,
			Output:      strings.TrimSpace(string(out)),
		}, fmt.Errorf("add firewall rule (may require Administrator): %w", err)
	}

	return FirewallResult{
		Provisioned: true,
		RuleName:    FirewallRuleName,
		Port:        port,
		Command:     cmdPreview,
		Output:      strings.TrimSpace(string(out)),
	}, nil
}
