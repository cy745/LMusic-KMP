#pragma once
#include <winsock2.h>
#include <ws2tcpip.h>
#include <iphlpapi.h>
#include <stdint.h>

// IANA interface types missing from older MinGW headers.
#ifndef IF_TYPE_WWANPP
#define IF_TYPE_WWANPP 243
#define IF_TYPE_WWANPP2 244
#endif

enum { KON_DISCONNECTED, KON_WIFI, KON_MOBILE, KON_ETHERNET, KON_BLUETOOTH, KON_OTHER };

typedef struct {
    unsigned int kind;
    char ipv4[INET_ADDRSTRLEN];
    char ipv6[INET6_ADDRSTRLEN];
} KonnectionNetwork;

// Use the active default route. An up but isolated Hyper-V adapter is common on Windows.
static inline void konnection_read_network(KonnectionNetwork *result, int include_addresses) {
    *result = (KonnectionNetwork){0};
    MIB_IPFORWARD_TABLE2 *routes;
    if (GetIpForwardTable2(AF_UNSPEC, &routes) != NO_ERROR) return;
    uint64_t best_cost = UINT64_MAX;
    NET_IFINDEX selected = 0;
    ADDRESS_FAMILY selected_family = AF_UNSPEC;
    for (ULONG i = 0; i < routes->NumEntries; ++i) {
        const MIB_IPFORWARD_ROW2 *route = &routes->Table[i];
        if (route->DestinationPrefix.PrefixLength != 0 || route->ValidLifetime == 0) continue;
        MIB_IPINTERFACE_ROW ip = {0};
        ip.Family = route->DestinationPrefix.Prefix.si_family;
        ip.InterfaceLuid = route->InterfaceLuid;
        if (GetIpInterfaceEntry(&ip) != NO_ERROR || !ip.Connected) continue;
        uint64_t cost = (uint64_t)route->Metric + ip.Metric;
        if (cost > best_cost || (cost == best_cost && selected_family == AF_INET)) continue;
        MIB_IF_ROW2 nic = {0};
        nic.InterfaceLuid = route->InterfaceLuid;
        if (GetIfEntry2(&nic) != NO_ERROR || nic.OperStatus != IfOperStatusUp ||
                nic.Type == IF_TYPE_SOFTWARE_LOOPBACK) continue;
        best_cost = cost;
        selected = route->InterfaceIndex;
        selected_family = ip.Family;
        if (nic.PhysicalMediumType == NdisPhysicalMediumBluetooth) result->kind = KON_BLUETOOTH;
        else if (nic.Type == IF_TYPE_IEEE80211) result->kind = KON_WIFI;
        else if (nic.Type == IF_TYPE_WWANPP || nic.Type == IF_TYPE_WWANPP2) result->kind = KON_MOBILE;
        else if (nic.Type == IF_TYPE_ETHERNET_CSMACD && nic.InterfaceAndOperStatusFlags.HardwareInterface) result->kind = KON_ETHERNET;
        else result->kind = KON_OTHER;
    }
    FreeMibTable(routes);
    if (!selected || !include_addresses) return;
    MIB_UNICASTIPADDRESS_TABLE *addresses;
    if (GetUnicastIpAddressTable(AF_UNSPEC, &addresses) != NO_ERROR) return;
    for (ULONG i = 0; i < addresses->NumEntries; ++i) {
        const MIB_UNICASTIPADDRESS_ROW *address = &addresses->Table[i];
        if (address->InterfaceIndex != selected || address->DadState != IpDadStatePreferred) continue;
        if (address->Address.si_family == AF_INET && !result->ipv4[0])
            InetNtopA(AF_INET, (void *)&address->Address.Ipv4.sin_addr, result->ipv4, sizeof(result->ipv4));
        if (address->Address.si_family == AF_INET6 && !result->ipv6[0])
            InetNtopA(AF_INET6, (void *)&address->Address.Ipv6.sin6_addr, result->ipv6, sizeof(result->ipv6));
    }
    FreeMibTable(addresses);
}
