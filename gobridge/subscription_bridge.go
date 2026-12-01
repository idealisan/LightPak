package gobridge

// Export the pure subscription/share-link logic to Kotlin as JSON strings.
// gomobile cannot bind Go structs, so every boundary value is a string.

import (
	"encoding/json"
	"strings"
)

func ParseSubscription(body string) (string, error) {
	servers, err := parseSubscriptionBody([]byte(body))
	if err != nil {
		return "", err
	}
	ensureServerIDs(servers)
	data, err := json.Marshal(servers)
	if err != nil {
		return "", err
	}
	return string(data), nil
}

func FetchSubscription(url, name string) (string, error) {
	sub := subscriptionConfig{ID: newServerID(), Name: name, URL: url}
	servers, err := fetchSubscriptionNodes(sub)
	if err != nil {
		return "", err
	}
	ensureServerIDs(servers)
	data, err := json.Marshal(servers)
	if err != nil {
		return "", err
	}
	return string(data), nil
}

func ParseShareLink(line string) (string, error) {
	server, err := parseShareLink(line)
	if err != nil {
		return "", err
	}
	servers := []serverConfig{server}
	ensureServerIDs(servers)
	data, err := json.Marshal(servers[0])
	if err != nil {
		return "", err
	}
	return string(data), nil
}

func ShareLink(serverJSON string) (string, error) {
	var server serverConfig
	if err := json.Unmarshal([]byte(serverJSON), &server); err != nil {
		return "", err
	}
	return shareLink(server)
}

// ensureServerIDs gives every imported node a non-empty, unique id. Parsers
// deliberately leave ids blank so the importer can assign fresh ones; the
// exported JSON is the importer boundary, so fill them here.
func ensureServerIDs(servers []serverConfig) {
	seen := make(map[string]bool, len(servers))
	for i := range servers {
		id := strings.TrimSpace(servers[i].ID)
		if id == "" || seen[id] {
			id = newServerID()
			servers[i].ID = id
		}
		seen[id] = true
	}
}
