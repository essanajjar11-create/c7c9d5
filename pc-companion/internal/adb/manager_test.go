package adb

import (
	"reflect"
	"testing"
)

func TestParseADBDevicesOutput(t *testing.T) {
	sample := `List of devices attached
* daemon not running; starting now at tcp:5037
* daemon started successfully
R5CR123456A	device
emulator-5554	offline
99081FFAZ00123	unauthorized
PIXEL9PRO001	device
`
	got := ParseADBDevicesOutput(sample)
	want := []string{"R5CR123456A", "PIXEL9PRO001"}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("ParseADBDevicesOutput() = %v, want %v", got, want)
	}
}
