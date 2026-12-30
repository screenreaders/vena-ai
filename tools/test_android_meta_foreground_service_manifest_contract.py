#!/usr/bin/env python3
"""Guard the Meta DAT foreground-service declarations used at runtime."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / "app/src/main/AndroidManifest.xml"
ANDROID = "{http://schemas.android.com/apk/res/android}"


class AndroidMetaForegroundServiceManifestContract(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.manifest = ET.parse(MANIFEST).getroot()

    def test_call_service_declares_connected_device_type(self):
        services = [
            service
            for service in self.manifest.findall("./application/service")
            if service.get(ANDROID + "name") == ".CallService"
        ]
        self.assertEqual(len(services), 1, "Expected one CallService declaration in the active app manifest.")
        types = set(services[0].get(ANDROID + "foregroundServiceType", "").split("|"))
        self.assertIn("connectedDevice", types)

    def test_connected_device_foreground_service_permission_is_declared(self):
        permissions = {
            node.get(ANDROID + "name")
            for node in self.manifest.findall("./uses-permission")
        }
        self.assertIn("android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE", permissions)

    def test_network_state_permission_is_declared_for_webrtc_network_monitor(self):
        permissions = {
            node.get(ANDROID + "name")
            for node in self.manifest.findall("./uses-permission")
        }
        self.assertIn("android.permission.ACCESS_NETWORK_STATE", permissions)


if __name__ == "__main__":
    unittest.main()
